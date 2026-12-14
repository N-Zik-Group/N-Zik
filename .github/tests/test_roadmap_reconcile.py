from pathlib import Path
import unittest


class RoadmapReconcileTest(unittest.TestCase):
    def test_mobile_caller_grants_assignment_permissions_to_shared_job(self):
        path = Path(__file__).resolve().parents[1] / "workflows" / "roadmap-reconcile.yml"
        workflow = path.read_text(encoding="utf-8")
        permissions, jobs = workflow.split("\npermissions:\n", 1)[1].split("\njobs:\n", 1)
        self.assertIn("  issues: write", permissions.splitlines())
        self.assertIn("  pull-requests: write", permissions.splitlines())
        reconcile = jobs.split("  reconcile:\n", 1)[1]
        self.assertIn(
            "    uses: N-Zik-Group/N-Zik-Workspace/.github/workflows/roadmap-reconcile-shared.yml@main",
            reconcile.splitlines(),
        )
        self.assertNotIn("    permissions:", reconcile)
