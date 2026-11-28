"""模型提供者。預設全是 Mock（零費用）。真實 API 只有在 ROOM_REAL_API=1 且金鑰、模型 ID 都設定、prices.json 有官方價格時才啟用；
要求真實模式但缺設定會明確報錯（ConfigError），不會靜默退回 Mock。金鑰只讀環境變數，不寫入 repo／APK／聊天。"""
import json, os, urllib.request, urllib.error


class Provider:
    name = "mock"
    model = "mock"
    real = False

    def complete(self, system, user, max_out):
        raise NotImplementedError


class MockProvider(Provider):
    """確定性的假模型：提案＝從官方候選挑第一個（或依 mock_knowledge 指定／棄權）；審查＝檢查提案值是否在候選內。"""
    def __init__(self, role, knowledge=None):
        self.role = role
        self.name = "mock-" + role
        self.knowledge = knowledge or {}

    def complete(self, system, user, max_out):
        ctx = json.loads(user)
        term = ctx["term"]
        cands = [c["id"] for c in ctx.get("stats", [])]
        if self.role == "proposer":
            k = self.knowledge.get(term)
            if k == "abstain" or (k is None and not cands):
                out = {"abstain": True, "reason": "候選不足，不強選", "kind": None, "value": None}
            elif k and isinstance(k, dict):
                out = {"abstain": False, "kind": k["kind"], "value": k["value"], "concept": k.get("concept", term),
                       "comparison": k.get("comparison", ">="), "source_note": "mock knowledge", "unresolved": ""}
            else:
                out = {"abstain": False, "kind": "stat", "value": cands[0], "concept": term, "comparison": ">=",
                       "source_note": "mock: top official candidate", "unresolved": ""}
        else:
            prop = ctx["candidate"]
            valid = (not prop.get("abstain")) and (
                (prop.get("kind") == "stat" and prop.get("value") in cands) or
                (prop.get("kind") == "rarity" and prop.get("value") in [r["option"] for r in ctx.get("rarities", [])]) or
                (prop.get("kind") == "category" and prop.get("value") in [r["option"] for r in ctx.get("categories", [])]))
            out = {"verdict": "approve" if valid else "reject", "reasons": [] if valid else ["提案值不在官方候選內或已棄權"]}
        return json.dumps(out, ensure_ascii=False), 0, 0


class OpenAIProvider(Provider):
    name = "openai"
    real = True

    def __init__(self, model, key):
        self.model, self.key = model, key

    def complete(self, system, user, max_out):
        body = {"model": self.model, "max_completion_tokens": max_out, "response_format": {"type": "json_object"},
                "messages": [{"role": "system", "content": system}, {"role": "user", "content": user}]}
        req = urllib.request.Request("https://api.openai.com/v1/chat/completions", json.dumps(body).encode(),
                                     {"Authorization": "Bearer " + self.key, "Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=60) as r:
            d = json.load(r)
        u = d.get("usage", {})
        return d["choices"][0]["message"]["content"], u.get("prompt_tokens", 0), u.get("completion_tokens", 0)


class AnthropicProvider(Provider):
    name = "anthropic"
    real = True

    def __init__(self, model, key):
        self.model, self.key = model, key

    def complete(self, system, user, max_out):
        body = {"model": self.model, "max_tokens": max_out, "system": system, "messages": [{"role": "user", "content": user}]}
        req = urllib.request.Request("https://api.anthropic.com/v1/messages", json.dumps(body).encode(),
                                     {"x-api-key": self.key, "anthropic-version": "2023-06-01", "Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=60) as r:
            d = json.load(r)
        u = d.get("usage", {})
        text = "".join(b.get("text", "") for b in d.get("content", []) if b.get("type") == "text")
        return text, u.get("input_tokens", 0), u.get("output_tokens", 0)


class ConfigError(Exception):
    pass


def build(mock_knowledge=None):
    """回傳 (proposer, reviewer)。沒有開 ROOM_REAL_API 才是 Mock；要求真實模式但設定缺任何一項 → 明確報錯，絕不靜默假裝真實回答。"""
    if os.environ.get("ROOM_REAL_API") == "1":
        need = ["OPENAI_API_KEY", "OPENAI_MODEL", "ANTHROPIC_API_KEY", "ANTHROPIC_MODEL"]
        missing = [k for k in need if not os.environ.get(k)]
        if missing:
            raise ConfigError("已要求真實 API 模式，但缺少設定：" + ", ".join(missing) + "（不會退回 Mock，請補齊或關閉 ROOM_REAL_API）")
        return (OpenAIProvider(os.environ["OPENAI_MODEL"], os.environ["OPENAI_API_KEY"]),
                AnthropicProvider(os.environ["ANTHROPIC_MODEL"], os.environ["ANTHROPIC_API_KEY"]))
    return MockProvider("proposer", mock_knowledge), MockProvider("reviewer", mock_knowledge)
