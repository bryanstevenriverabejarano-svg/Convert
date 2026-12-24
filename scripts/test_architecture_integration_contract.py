"""Architecture regression checks complement JVM tests: no private prompt reaches node routing."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


def source(path):
    return (ROOT / path).read_text(encoding="utf-8")


class IntegratedArchitectureContracts(unittest.TestCase):
    def test_private_self_model_generation_uses_existing_phone_only_route(self):
        mind = source("app/src/main/java/salve/core/MindRuntime.java")
        local = mind.split("private MindGenerator local(SalveLLM.Role role)", 1)[1].split(
            "    /**", 1)[0]
        self.assertIn("generateLocalResult(prompt, role, null)", local)
        self.assertNotIn(".generateResult(", local)
        goals = source("app/src/main/java/salve/core/GoalAutonomyRuntime.java")
        self.assertIn(
            "generateLocalResult(prompt, SalveLLM.Role.EVALUADOR, null)", goals)
        self.assertNotIn("generateResult(prompt, SalveLLM.Role.EVALUADOR)", goals)

    def test_periodic_sleep_dream_and_play_are_not_independent_when_focused(self):
        # Periodic cognition is now disabled; one explicit owner grant and the shared
        # exclusive lease are required by all three entrypoints. A Boolean flag is
        # not authorization. JVM BackgroundGrantGateTest and BackgroundMindGateTest
        # exercise the actual grant/lease state machines.
        for name in ("DreamWorker", "PlayWorker", "SleepFocusWorker"):
            worker = source(f"app/src/main/java/salve/work/{name}.java")
            self.assertIn("getInputData().getString(BackgroundWorkAuthorization.TOKEN)", worker)
            self.assertIn("BackgroundWorkAuthorization.current(app,TASK,token)", worker)
            self.assertIn("BackgroundWorkAuthorization.claim(app,TASK,token)", worker)
            self.assertIn("BackgroundWorkAuthorization.issue(app,TASK)", worker)
            self.assertIn("BackgroundMindGate.get().acquire(", worker)
            self.assertIn("BackgroundWorkAuthorization.data(token)", worker)
            self.assertIn("cancelUniqueWork(", worker)
            self.assertNotIn("enqueueUniquePeriodicWork(", worker)
        visual = source("app/src/main/java/salve/work/AutoSleepWorker.java")
        self.assertNotIn("SleepFocusWorker.start(", visual)
        self.assertNotIn("BackgroundWorkAuthorization.issue(", visual)
        sleep = source("app/src/main/java/salve/work/SleepFocusWorker.java")
        self.assertIn("if(automatic)return;", sleep)

    def test_tool_discovery_expands_only_the_existing_authorized_catalog(self):
        prompt = source("app/src/main/java/salve/core/cognition/CognitivePrompt.java")
        turn = source("app/src/main/java/salve/core/MotorConversacional.java")
        self.assertIn("return limitTools(available, 0);", prompt)
        self.assertIn("promptBudgetChars >= 9000 ? 1100", prompt)
        # The new objective frame may reorder ONLY the authorized catalog.
        # Preserve the catalog builder, bounded ranking and budget truncation.
        objective = source("app/src/main/java/salve/core/cognition/TurnObjective.java")
        self.assertIn("CognitiveToolCatalog.build(", turn)
        self.assertIn("Map<String, CognitiveTurn.Tool> offered = cognitiveTools(", turn)
        self.assertIn("CognitivePrompt.prioritize(offered, input)", turn)
        self.assertIn("objective.rankAuthorized(offered)", turn)
        self.assertIn("CapabilityPlanner.rank(authorized, input)", objective)
        self.assertIn("CognitivePrompt.limitTools(ranked, catalogPromptBudget)", turn)


if __name__ == "__main__":
    unittest.main()
