import json
from pathlib import Path
import subprocess
from unittest.mock import MagicMock, patch
import pytest
from sqlalchemy import create_engine

from app.db import create_session_factory, init_sqlite_schema
from app.runtime.queue import RunQueueService
from app.runtime.worker import (
    ClaudeStreamExecutor,
    RuntimeWorker,
    SubprocessClaudeExecutor,
    parse_stream_json_line,
)


class FakeStreamExecutor:
    """测试用仿真实流式执行器。"""

    def __init__(self, lines: list[str]) -> None:
        self.lines = lines
        self.seen_workspace: Path | None = None

    def execute(
        self,
        prompt: str,
        workspace_dir: Path,
        mcp_config_path: Path,
        max_turns: int = 8,
        max_budget_usd: float = 1.0,
    ):
        self.seen_workspace = workspace_dir
        assert (workspace_dir / "SKILL.md").exists()
        assert mcp_config_path.exists()
        for ln in self.lines:
            yield ln


class FailingStreamExecutor:
    """测试用故障流式执行器。"""

    def __init__(self, error_message: str = "Executor crash simulation") -> None:
        self.error_message = error_message
        self.seen_workspace: Path | None = None

    def execute(
        self,
        prompt: str,
        workspace_dir: Path,
        mcp_config_path: Path,
        max_turns: int = 8,
        max_budget_usd: float = 1.0,
    ):
        self.seen_workspace = workspace_dir
        assert workspace_dir.exists()
        raise RuntimeError(self.error_message)


def test_worker_provisions_sandbox_parses_stream_json_and_cleans_up(tmp_path):
    skills_root = tmp_path / "skills"
    (skills_root / "disease-t2dm").mkdir(parents=True)
    (skills_root / "disease-t2dm" / "SKILL.md").write_text("# T2DM Skill", encoding="utf-8")

    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    stream_lines = [
        json.dumps({
            "type": "assistant",
            "message": {
                "content": [
                    {"type": "thinking", "thinking": "Checking glucose trend"},
                    {"type": "tool_use", "name": "get_patient_summary", "input": {"patientPseudoId": "PSEUDO-1"}},
                ]
            },
        }),
        json.dumps({
            "type": "assistant",
            "message": {
                "content": [
                    {"type": "text", "text": "建议继续监测空腹血糖。"},
                ]
            },
        }),
        json.dumps({"type": "result", "result": "建议继续监测空腹血糖。"}),
    ]

    with Session() as db:
        q = RunQueueService()
        run = q.enqueue_run(
            db,
            role_profile="DOCTOR_COPILOT",
            disease_code="T2DM",
            prompt="生成诊前摘要",
            context={"actor_id": "DOC-1"},
        )
        executor = FakeStreamExecutor(stream_lines)
        worker = RuntimeWorker(skills_dir=skills_root, work_root=tmp_path / "runs", executor=executor)
        done = worker.process_next_run(db, worker_id="w-1")

        assert done is not None
        assert done.status == "COMPLETED"
        assert "建议继续监测空腹血糖" in (done.final_output or "")
        assert [e.event_type for e in done.events] == ["thinking", "tool_use", "text", "result"]
        assert executor.seen_workspace is not None and not executor.seen_workspace.exists()


def test_parse_stream_json_handles_plain_text_fallback():
    events = parse_stream_json_line("not json")
    assert events == [("raw", {"line": "not json"})]

    # Non-dict JSON fallback
    events_num = parse_stream_json_line("12345")
    assert events_num == [("raw", {"line": "12345"})]

    # Other event type
    events_custom = parse_stream_json_line(json.dumps({"type": "system", "data": "hello"}))
    assert events_custom == [("system", {"type": "system", "data": "hello"})]


def test_worker_handles_executor_failure_and_cleans_up(tmp_path):
    skills_root = tmp_path / "skills"
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        q = RunQueueService()
        run = q.enqueue_run(
            db,
            role_profile="DOCTOR_COPILOT",
            disease_code="T2DM",
            prompt="诊断执行测试",
            context={"actor_id": "DOC-FAIL"},
        )
        executor = FailingStreamExecutor("Simulation of LLM timeout")
        worker = RuntimeWorker(skills_dir=skills_root, work_root=tmp_path / "runs", executor=executor)
        with patch.object(db, "rollback", wraps=db.rollback) as spy_rollback:
            done = worker.process_next_run(db, worker_id="w-fail")
            spy_rollback.assert_called_once()

        assert done is not None
        assert done.status == "FAILED"
        assert "Simulation of LLM timeout" in (done.error_message or "")
        assert executor.seen_workspace is not None and not executor.seen_workspace.exists()


def test_worker_empty_queue_returns_none(tmp_path):
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    with Session() as db:
        executor = FakeStreamExecutor([])
        worker = RuntimeWorker(work_root=tmp_path / "runs", executor=executor)
        done = worker.process_next_run(db, worker_id="w-idle")
        assert done is None


def test_worker_defensive_context_and_default_skill(tmp_path):
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    class CaptureExecutor:
        def __init__(self) -> None:
            self.captured_prompt: str | None = None
            self.seen_workspace: Path | None = None

        def execute(self, prompt: str, workspace_dir: Path, mcp_config_path: Path, max_turns: int = 8, max_budget_usd: float = 1.0):
            self.captured_prompt = prompt
            self.seen_workspace = workspace_dir
            # Check default SKILL.md was generated
            skill_text = (workspace_dir / "SKILL.md").read_text(encoding="utf-8")
            assert "Default clinical protocol" in skill_text
            # Check mcp_config.json was generated with actor_id=SYSTEM
            cfg = json.loads(mcp_config_path.read_text(encoding="utf-8"))
            env = cfg["mcpServers"]["yfx-tools"]["env"]
            assert env["YFX_MCP_ACTOR_ID"] == "SYSTEM"
            yield json.dumps({"type": "result", "result": "OK"})

    with Session() as db:
        q = RunQueueService()
        # Enqueue with non-dict/null context_json directly by setting context=None
        run = q.enqueue_run(
            db,
            role_profile="CURATOR",
            disease_code="UNKNOWN",
            prompt="知识审校任务",
            context=None,
        )
        executor = CaptureExecutor()
        worker = RuntimeWorker(skills_dir=tmp_path / "empty_skills", work_root=tmp_path / "runs", executor=executor)
        done = worker.process_next_run(db, worker_id="w-curator")

        assert done is not None
        assert done.status == "COMPLETED"
        assert done.final_output == "OK"
        assert executor.seen_workspace is not None and not executor.seen_workspace.exists()


def test_worker_empty_result_preserves_streamed_text(tmp_path):
    skills_root = tmp_path / "skills"
    engine = create_engine("sqlite:///:memory:")
    init_sqlite_schema(engine)
    Session = create_session_factory(engine)

    stream_lines = [
        json.dumps({
            "type": "assistant",
            "message": {
                "content": [
                    {"type": "text", "text": "第一步分析完成。"},
                    {"type": "text", "text": "第二步建议完成。"},
                ]
            },
        }),
        # 空结果或纯空白结果，不应覆盖前面的 text_chunks
        json.dumps({"type": "result", "result": ""}),
    ]

    with Session() as db:
        q = RunQueueService()
        run = q.enqueue_run(
            db,
            role_profile="DOCTOR_COPILOT",
            disease_code="T2DM",
            prompt="测试空 result 事件",
            context={"actor_id": "DOC-1"},
        )
        executor = FakeStreamExecutor(stream_lines)
        worker = RuntimeWorker(skills_dir=skills_root, work_root=tmp_path / "runs", executor=executor)
        done = worker.process_next_run(db, worker_id="w-preserve")

        assert done is not None
        assert done.status == "COMPLETED"
        assert done.final_output == "第一步分析完成。\n第二步建议完成。"


def test_subprocess_executor_lifecycle_and_nonzero_exit(tmp_path):
    executor = SubprocessClaudeExecutor(claude_bin="dummy-claude")
    workspace = tmp_path / "ws"
    workspace.mkdir()
    mcp_config = tmp_path / "mcp.json"
    mcp_config.write_text("{}", encoding="utf-8")

    # Mock Popen to test non-zero exit code with stderr written to file (no PIPE deadlock)
    mock_proc = MagicMock()
    mock_proc.stdout = iter(["line1\n", "line2\n"])
    mock_proc.wait.return_value = 1
    mock_proc.poll.return_value = 1

    def side_effect_popen(*args, **kwargs):
        stderr_arg = kwargs.get("stderr")
        assert stderr_arg is not None
        assert stderr_arg != subprocess.PIPE  # 避免 PIPE 缓冲区满死锁
        # 模拟子进程将错误信息输出到 stderr 目标文件
        stderr_arg.write("Token limit exceeded\n")
        stderr_arg.flush()
        return mock_proc

    with patch("subprocess.Popen", side_effect=side_effect_popen) as mock_popen:
        gen = executor.execute("hello", workspace, mcp_config)
        with pytest.raises(RuntimeError) as exc_info:
            list(gen)
        assert "Claude Code exited with 1: Token limit exceeded" in str(exc_info.value)
        mock_popen.assert_called_once()
        assert (workspace / "claude_stderr.log").exists()

    # Mock Popen early break (iterator closes early) to verify termination in finally
    mock_proc_break = MagicMock()
    mock_proc_break.stdout = iter(["first_line\n", "second_line\n"])
    mock_proc_break.poll.return_value = None  # Still running

    with patch("subprocess.Popen", return_value=mock_proc_break):
        gen = executor.execute("hello", workspace, mcp_config)
        first = next(gen)
        assert first == "first_line"
        gen.close()  # Generator closed early
        mock_proc_break.terminate.assert_called_once()
