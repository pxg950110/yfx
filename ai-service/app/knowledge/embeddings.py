"""向量嵌入提供方抽象与轻量哈希嵌入实现。"""

import hashlib
import math
import re
from typing import Protocol


class EmbeddingProvider(Protocol):
    """文本向量化嵌入提供方协议接口。"""

    model_id: str
    dim: int

    def embed(self, text: str) -> list[float]:
        """将输入文本转化为浮点数向量列表。"""
        ...


class LocalHashEmbeddingProvider:
    """基于 N-gram 哈希的确定性离线向量嵌入提供方，用于离线测试与零依赖本地开发。"""

    def __init__(self, model_id: str = "local-hash-384", dim: int = 384) -> None:
        """初始化哈希嵌入提供方。

        Args:
            model_id: 嵌入模型标识字符串。
            dim: 嵌入向量维度（默认为 384）。
        """
        if dim <= 0:
            raise ValueError("dim must be greater than 0")
        self.model_id = model_id
        self.dim = dim

    def embed(self, text: str) -> list[float]:
        """计算文本的确定性 N-gram 特征哈希向量并进行 L2 归一化。

        Args:
            text: 待嵌入文本。

        Returns:
            L2 归一化后的浮点数向量列表。
        """
        vec = [0.0] * self.dim
        tokens = re.findall(r"[A-Za-z0-9_]+|[一-鿿]", text.lower())
        if not tokens:
            return vec
        # 增加一元分词与二元字符重叠（针对中英文双字短语）
        features = list(tokens) + [tokens[i] + tokens[i + 1] for i in range(len(tokens) - 1)]
        for feat in features:
            digest = hashlib.blake2b(feat.encode("utf-8"), digest_size=8).digest()
            idx = int.from_bytes(digest[:4], "little") % self.dim
            sign = 1.0 if (digest[4] & 1) == 0 else -1.0
            vec[idx] += sign
        norm = math.sqrt(sum(v * v for v in vec)) or 1.0
        return [round(v / norm, 6) for v in vec]


def cosine_similarity(a: list[float], b: list[float]) -> float:
    """计算两个向量之间的余弦相似度。

    Args:
        a: 向量 A。
        b: 向量 B。

    Returns:
        余弦相似度（[-1.0, 1.0]），当向量为空、维度不一致或范数为 0 时返回 0.0。
    """
    if len(a) != len(b) or not a:
        return 0.0
    dot = sum(x * y for x, y in zip(a, b))
    na = math.sqrt(sum(x * x for x in a))
    nb = math.sqrt(sum(y * y for y in b))
    if na == 0.0 or nb == 0.0:
        return 0.0
    return dot / (na * nb)
