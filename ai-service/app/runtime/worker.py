"""Multica 风格 Claude Code Worker 与沙箱隔离执行器模块。"""

from collections.abc import Iterator
import json
import logging
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from typing import Protocol

from sqlalchemy.orm import Session

from app.enrichment.service import CoreServiceBridge
from app.mcp_servers.profiles import build_mcp_config
from app.runtime.models import AgentRun
from app.runtime.queue import RunQueueService

logger = logging.getLogger(__name__)

ROLE_SKILL_MAP: dict[str, str] = {
    "ENRICHER": "data-enricher",
    "CURATOR": "knowledge-curator",
    "PATIENT_COMPANION": "patient-companion",
    "RESEARCHER": "clinical-researcher",
}

DISEASE_SKILL_MAP: dict[str, str] = {
    "T2DM": "disease-t2dm",
    "HTN": "disease-htn",
}

DISEASE_CODE_PATTERN = re.compile(r"^[A-Za-z0-9_-]+$")


class ClaudeStreamExecutor(Protocol):
    """Claude 流式执行器协议接口。"""

    def execute(
        self,
        prompt: str,
        workspace_dir: Path,
        mcp_config_path: Path,
        max_turns: int = 8,
        max_budget_usd: float = 1.0,
    ) -> Iterator[str]:
        """执行 Agent 提示词并返回 stream-json 原始文本行迭代器。"""
        ...


class SubprocessClaudeExecutor:
    """调用本地 Claude Code CLI 并以 stream-json 流式读取执行事件。"""

    def __init__(self, claude_bin: str = "claude") -> None:
        """初始化 SubprocessClaudeExecutor。

        Args:
            claude_bin: 本地 Claude Code 可执行文件路径或名称。
        """
        self._bin = shutil.which(claude_bin) or claude_bin

    def execute(
        self,
        prompt: str,
        workspace_dir: Path,
        mcp_config_path: Path,
        max_turns: int = 8,
        max_budget_usd: float = 1.0,
    ) -> Iterator[str]:
        """启动 Claude Code 子进程并以 stream-json 流式读取事件行。

        Args:
            prompt: 组装后的任务提示词。
            workspace_dir: 隔离工作空间目录。
            mcp_config_path: 注入的 mcp_config.json 路径。
            max_turns: 最大对话轮次上限。
            max_budget_usd: 本次执行的最大美元预算。

        Yields:
            每一行标准输出中的原始文本。

        Raises:
            RuntimeError: 当子进程退出码非零时抛出，附带 stderr 详细错误信息。
        """
        cmd = [
            self._bin,
            "-p",
            prompt,
            "--output-format",
            "stream-json",
            "--verbose",
            "--max-turns",
            str(max_turns),
            "--max-budget-usd",
            str(max_budget_usd),
            "--mcp-config",
            str(mcp_config_path),
        ]
        stderr_path = workspace_dir / "claude_stderr.log"
        stderr_file = open(stderr_path, "w", encoding="utf-8")
        proc = None
        try:
            proc = subprocess.Popen(
                cmd,
                cwd=str(workspace_dir),
                stdout=subprocess.PIPE,
                stderr=stderr_file,
                text=True,
                encoding="utf-8",
            )
            assert proc.stdout is not None
            for line in proc.stdout:
                line = line.strip()
                if line:
                    yield line
            rc = proc.wait()
            if not stderr_file.closed:
                stderr_file.close()
            if rc != 0:
                err = ""
                if stderr_path.exists():
                    try:
                        err = stderr_path.read_text(encoding="utf-8").strip()
                    except Exception:
                        pass
                raise RuntimeError(f"Claude Code exited with {rc}: {err}")
        finally:
            if proc is not None and proc.poll() is None:
                try:
                    proc.terminate()
                    proc.wait(timeout=5)
                except Exception:
                    proc.kill()
                    proc.wait()
            if proc is not None and proc.stdout and hasattr(proc.stdout, "closed") and not proc.stdout.closed:
                proc.stdout.close()
            if not stderr_file.closed:
                stderr_file.close()


def parse_stream_json_line(line: str) -> list[tuple[str, dict]]:
    """解析 Claude Code stream-json 格式的单行输出为事件流元组。

    Args:
        line: 原始输出行字符串。

    Returns:
        包含 (event_type, payload_dict) 的事件元组列表。
    """
    try:
        obj = json.loads(line)
    except json.JSONDecodeError:
        return [("raw", {"line": line})]

    if not isinstance(obj, dict):
        return [("raw", {"line": line})]

    events: list[tuple[str, dict]] = []
    msg_type = obj.get("type")
    if msg_type == "assistant":
        msg = obj.get("message")
        content = msg.get("content", []) if isinstance(msg, dict) else []
        for block in content:
            if not isinstance(block, dict):
                continue
            btype = block.get("type")
            if btype == "thinking":
                events.append(("thinking", {"thinking": block.get("thinking", "")}))
            elif btype == "tool_use":
                events.append(("tool_use", {"name": block.get("name", ""), "input": block.get("input", {})}))
            elif btype == "text":
                events.append(("text", {"text": block.get("text", "")}))
    elif msg_type == "result":
        events.append(("result", {"result": obj.get("result", "")}))
    else:
        events.append((msg_type or "event", obj))
    return events


class LocalClinicalDemoExecutor:
    """本地离线临床流式执行器，用于离线环境或演示模式下生成带权威溯源引用的 stream-json。"""

    def __init__(
        self,
        bridge: CoreServiceBridge | None = None,
        session_factory=None,
    ) -> None:
        self._bridge = bridge or CoreServiceBridge()
        self._session_factory = session_factory

    def execute(
        self,
        prompt: str,
        workspace_dir: Path,
        mcp_config_path: Path,
        max_turns: int = 8,
        max_budget_usd: float = 1.0,
    ) -> Iterator[str]:
        """执行本地演示流式事件生成，检索指南切片并产生规范的 stream-json。"""
        ctx: dict = {}
        context_file = workspace_dir / "context.json"
        if context_file.exists():
            try:
                ctx = json.loads(context_file.read_text(encoding="utf-8"))
            except Exception:
                ctx = {}
        if not isinstance(ctx, dict):
            ctx = {}

        patient_pseudo_id = ctx.get("patientPseudoId")
        role_profile = ctx.get("role_profile", "")
        disease_code = ctx.get("disease_code") or "T2DM"

        # 若存在 patientPseudoId 且非纯科研角色，尝试检索脱敏患者档案（离线网络故障安全吞咽）
        if patient_pseudo_id and role_profile != "RESEARCHER":
            try:
                self._bridge.get_patient_summary(patient_pseudo_id)
            except Exception as exc:
                logger.debug("LocalClinicalDemoExecutor patient summary fetch offline: %s", exc)

        # 混合检索知识库以获得真实的 [chunk:<id>] 证据
        chunks = []
        try:
            from app.knowledge.embeddings import LocalHashEmbeddingProvider
            from app.knowledge.retriever import HybridRetriever

            retriever = HybridRetriever(embedder=LocalHashEmbeddingProvider())
            if self._session_factory:
                db_ctx = self._session_factory()
            else:
                from app.db import SessionLocal
                db_ctx = SessionLocal()

            with db_ctx as db:
                chunks = retriever.search(db, query=prompt[:100], disease_code=disease_code, top_k=3)
        except Exception as exc:
            logger.debug("LocalClinicalDemoExecutor hybrid retrieval offline/fallback: %s", exc)

        # 1. 产出 assistant thinking 事件
        thinking_text = f"正在分析专病临床上下文 [病种: {disease_code}, 患者标识: {patient_pseudo_id or '未绑定'}]..."
        yield json.dumps({
            "type": "assistant",
            "message": {
                "content": [
                    {"type": "thinking", "thinking": thinking_text}
                ]
            }
        }, ensure_ascii=False)

        # 2. 产出 assistant tool_use 事件
        tool_name = "get_patient_summary" if patient_pseudo_id else "search_knowledge"
        tool_args = {"patientPseudoId": patient_pseudo_id} if patient_pseudo_id else {"query": prompt[:50], "disease_code": disease_code}
        yield json.dumps({
            "type": "assistant",
            "message": {
                "content": [
                    {"type": "tool_use", "name": tool_name, "input": tool_args}
                ]
            }
        }, ensure_ascii=False)

        # 3. 产出 assistant text 事件（包含真实的 [chunk:<id>] 标注）
        citation_tags = [f"[chunk:{c.chunk_id}]" for c in chunks]
        if chunks:
            evidence_lines = "\n".join(f"- {c.title} ({c.section_path}): {c.content[:80]}... [chunk:{c.chunk_id}]" for c in chunks)
            citations_header = f"依据专病权威指南证据 {', '.join(citation_tags)} 综合研判："
        else:
            evidence_lines = "- 遵循专病标准化临床实践指南路径指引。"
            citations_header = "依据专病临床诊疗指南："

        patient_info_str = f"针对患者 {patient_pseudo_id} 的病历指标，" if patient_pseudo_id else ""
        text_content = (
            f"{patient_info_str}{citations_header}\n"
            f"{evidence_lines}\n"
            "建议密切监测空腹血糖、糖化血红蛋白、血压与尿微量白蛋白变化，遵医嘱个体化干预并定期随访。"
        )

        yield json.dumps({
            "type": "assistant",
            "message": {
                "content": [
                    {"type": "text", "text": text_content}
                ]
            }
        }, ensure_ascii=False)

        # 4. 产出 result 事件
        yield json.dumps({"type": "result", "result": text_content}, ensure_ascii=False)


class RuntimeWorker:
    """认领队列任务、准备隔离工作区并执行 Claude Code Runtime。"""

    def __init__(
        self,
        skills_dir: Path | None = None,
        work_root: Path | None = None,
        executor: ClaudeStreamExecutor | None = None,
    ) -> None:
        """初始化 RuntimeWorker。

        Args:
            skills_dir: 专病与角色 Skills 根目录，默认定位仓库根目录/skills。
            work_root: 执行工作区根目录，跨平台默认使用临时目录下的 yfx-runs。
            executor: 流式执行器实例，未提供时检测环境，缺 key/cli 时自动选用 LocalClinicalDemoExecutor。
        """
        repo_root = Path(__file__).resolve().parents[3]
        self._skills_dir = Path(skills_dir or (repo_root / "skills"))
        self._work_root = Path(work_root) if work_root is not None else (Path(tempfile.gettempdir()) / "yfx-runs")

        if executor is None:
            has_claude = bool(shutil.which("claude"))
            has_api_key = bool(os.environ.get("ANTHROPIC_API_KEY"))
            if has_claude and has_api_key:
                self._executor = SubprocessClaudeExecutor()
            else:
                self._executor = LocalClinicalDemoExecutor()
        else:
            self._executor = executor

        self._queue = RunQueueService()

    def _prepare_workspace(self, run: AgentRun, workspace: Path) -> Path:
        """为 Run 准备隔离的工作空间目录，注入 Skill 指引、上下文文件与 MCP 配置。

        Args:
            run: 待执行的 AgentRun 实例。
            workspace: 该 Run 专用的工作目录路径。

        Returns:
            生成的 mcp_config.json 绝对路径。
        """
        workspace.mkdir(parents=True, exist_ok=True)
        skill_name = ROLE_SKILL_MAP.get(run.role_profile) or DISEASE_SKILL_MAP.get(run.disease_code)
        if not skill_name:
            code = run.disease_code
            if code and DISEASE_CODE_PATTERN.match(code):
                candidate = f"disease-{code.lower()}"
                candidate_path = (self._skills_dir / candidate).resolve()
                if candidate_path.is_relative_to(self._skills_dir.resolve()):
                    if (self._skills_dir / candidate).exists():
                        skill_name = candidate
                    else:
                        logger.warning("No skill found for disease_code=%s, falling back to disease-t2dm", code)
                        skill_name = "disease-t2dm"
                else:
                    logger.warning("Unsafe skill path for disease_code=%s, falling back to disease-t2dm", code)
                    skill_name = "disease-t2dm"
            else:
                logger.warning("Invalid or missing disease_code=%s, falling back to disease-t2dm", code)
                skill_name = "disease-t2dm"
        skill_src = self._skills_dir / skill_name
        if skill_src.exists():
            for item in skill_src.iterdir():
                dest = workspace / item.name
                if item.is_dir():
                    shutil.copytree(item, dest, dirs_exist_ok=True)
                else:
                    shutil.copy2(item, dest)
        else:
            (workspace / "SKILL.md").write_text(f"# {skill_name}\nDefault clinical protocol.\n", encoding="utf-8")

        context_raw = run.context_json or "{}"
        (workspace / "context.json").write_text(context_raw, encoding="utf-8")

        try:
            ctx = json.loads(context_raw)
        except Exception:
            ctx = {}
        if not isinstance(ctx, dict):
            ctx = {}

        actor_id = str(ctx.get("actor_id", "SYSTEM"))
        mcp_cfg = build_mcp_config(run.role_profile, actor_id=actor_id, workspace_dir=workspace)
        mcp_path = workspace / "mcp_config.json"
        mcp_path.write_text(json.dumps(mcp_cfg, ensure_ascii=False, indent=2), encoding="utf-8")
        return mcp_path

    def process_next_run(self, db: Session, worker_id: str = "worker-1") -> AgentRun | None:
        """从队列中抢占下一个 Run，构建沙箱环境执行并回填事件与最终结果。

        Args:
            db: 数据库会话。
            worker_id: 当前 Worker 标识。

        Returns:
            更新后的 AgentRun 实例，若无待执行任务则返回 None。
        """
        run = self._queue.claim_next_run(db, worker_id=worker_id)
        if run is None:
            return None

        self._queue.mark_running(db, run.id)
        workspace = self._work_root / f"run-{run.id}"
        try:
            mcp_path = self._prepare_workspace(run, workspace)
            skill_text = (workspace / "SKILL.md").read_text(encoding="utf-8")
            composed_prompt = f"{skill_text}\n\n---\nContext file: context.json\nTask:\n{run.prompt}"
            text_chunks: list[str] = []
            final_result: str | None = None

            for raw_line in self._executor.execute(composed_prompt, workspace, mcp_path):
                for evt_type, payload in parse_stream_json_line(raw_line):
                    self._queue.append_event(db, run.id, evt_type, payload)
                    if evt_type == "text":
                        text_chunks.append(payload.get("text", ""))
                    elif evt_type == "result":
                        final_result = payload.get("result")

            output = final_result if (final_result and final_result.strip()) else "\n".join(text_chunks)
            self._queue.complete_run(db, run.id, final_output=output)
        except Exception as exc:
            db.rollback()
            self._queue.fail_run(db, run.id, str(exc))
        finally:
            shutil.rmtree(workspace, ignore_errors=True)

        return self._queue.get_run(db, run.id)
