"""
Contextual RL Policy Agent (Epsilon-Greedy Multi-Armed Bandit / Q-Learning) for ExamIQ Pixie.
Learns optimal retrieval depth (top_k) and teaching/explanation strategies per student
question state from explicit 👍 / 👎 feedback and intrinsic RAG confidence signals.
"""

from __future__ import annotations

import json
import os
import random
import tempfile
import threading
from typing import Any, Dict, List, Optional, Tuple

import numpy as np


DEFAULT_POLICY_PATH = os.environ.get("PIXIE_RL_POLICY_PATH") or os.path.join(
    os.path.dirname(os.path.abspath(__file__)), "pixie_rl_policy.json"
)


class PixieRLEnvironmentAgent:
    """
    Contextual Q-Learning / Multi-Armed Bandit Agent for ExamIQ Pixie.
    Learns optimal teaching/retrieval strategies from student feedback in the live environment.
    """

    def __init__(
        self,
        policy_path: str = DEFAULT_POLICY_PATH,
        lr: float = 0.15,
        epsilon: float = 0.2,
    ):
        self.policy_path = policy_path
        self.lr = lr              # Learning rate
        self.epsilon = epsilon    # 20% exploration, 80% best learned strategy
        self.lock = threading.Lock()

        # Pixie ke Actions (Answer & Retrieval Strategies)
        self.actions: Dict[int, Dict[str, Any]] = {
            0: {
                "name": "concise_exam_bullets",
                "top_k": 3,
                "instruction": "Answer in crisp, high-yield exam bullet points strictly grounded in the notes.",
            },
            1: {
                "name": "deep_analogy_example",
                "top_k": 5,
                "instruction": "Explain the concept step-by-step using a simple analogy and clear examples from the notes.",
            },
            2: {
                "name": "formula_and_numerical",
                "top_k": 4,
                "instruction": "Highlight key formulas, definitions, and step-by-step problem solving from the notes.",
            },
            3: {
                "name": "active_recall_quiz",
                "top_k": 4,
                "instruction": "Give a clear summary from the notes and end with 1 quick practice question to test understanding.",
            },
        }
        self.q_table: Dict[str, List[float]] = self._load_policy()

    def _normalize_row(self, row: Optional[List[Any]]) -> List[float]:
        n = len(self.actions)
        if not isinstance(row, list):
            return [0.0] * n
        vals: List[float] = []
        for idx in range(n):
            try:
                vals.append(float(row[idx]))
            except (IndexError, TypeError, ValueError):
                vals.append(0.0)
        return vals

    def _load_policy(self) -> Dict[str, List[float]]:
        if os.path.exists(self.policy_path):
            try:
                with open(self.policy_path, "r", encoding="utf-8") as f:
                    raw = json.load(f)
                if isinstance(raw, dict):
                    return {str(k): self._normalize_row(v) for k, v in raw.items()}
            except Exception:
                return {}
        return {}

    def _save_policy(self) -> None:
        parent = os.path.dirname(os.path.abspath(self.policy_path))
        os.makedirs(parent, exist_ok=True)
        fd, tmp_path = tempfile.mkstemp(prefix=".rl_policy_", suffix=".tmp", dir=parent)
        try:
            with os.fdopen(fd, "w", encoding="utf-8") as f:
                json.dump(self.q_table, f, indent=4)
            os.replace(tmp_path, self.policy_path)
        except Exception:
            if os.path.exists(tmp_path):
                try:
                    os.unlink(tmp_path)
                except OSError:
                    pass
            raise

    def get_q_table(self) -> Dict[str, List[float]]:
        with self.lock:
            self.q_table = self._load_policy() or self.q_table
            return {k: list(v) for k, v in self.q_table.items()}

    def get_state(self, question: str, has_current_card: bool = False) -> str:
        """Detect environment state from student's question and study card context."""
        q = (question or "").lower()
        if has_current_card:
            return "flashcard_doubt"
        if any(w in q for w in ("derive", "formula", "solve", "numerical", "calculate", "equation", "code")):
            return "problem_solving"
        if any(w in q for w in ("summary", "summarize", "revision", "important", "short", "points", "bullet")):
            return "quick_revision"
        if any(w in q for w in ("why", "how", "explain", "difference", "concept", "compare")):
            return "deep_concept"
        return "general_doubt"

    def select_action(self, state: str) -> Tuple[int, Dict[str, Any]]:
        """Epsilon-Greedy Policy: select best retrieval + explanation strategy for the state."""
        with self.lock:
            disk_table = self._load_policy()
            if disk_table:
                self.q_table = disk_table
            if state not in self.q_table:
                self.q_table[state] = [0.0] * len(self.actions)

            q_vals = self.q_table[state]
            if random.random() < self.epsilon:
                action_id = random.choice(list(self.actions.keys()))
            else:
                max_q = float(np.max(q_vals))
                best_ids = [idx for idx, val in enumerate(q_vals) if val == max_q]
                action_id = int(random.choice(best_ids)) if len(best_ids) > 1 else int(np.argmax(q_vals))

            return action_id, self.actions[action_id]

    def step_reward(self, state: str, action_id: int, reward: float) -> Dict[str, Any]:
        """Update Q-value for (state, action_id) from observed environment reward and persist policy."""
        with self.lock:
            disk_table = self._load_policy()
            if disk_table:
                self.q_table = disk_table
            if state not in self.q_table:
                self.q_table[state] = [0.0] * len(self.actions)

            action_id = int(action_id)
            if action_id not in self.actions:
                raise ValueError(f"Unknown actionId: {action_id}")

            old_q = float(self.q_table[state][action_id])
            new_q = old_q + self.lr * (float(reward) - old_q)
            self.q_table[state][action_id] = round(new_q, 4)
            self._save_policy()
            return {
                "state": state,
                "actionId": action_id,
                "strategy": self.actions[action_id]["name"],
                "newQValue": self.q_table[state][action_id],
                "qTable": {k: list(v) for k, v in self.q_table.items()},
            }
