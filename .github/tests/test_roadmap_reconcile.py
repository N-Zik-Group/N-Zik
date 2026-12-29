from pathlib import Path
import unittest


class RoadmapReconcileTest(unittest.TestCase):
    def test_mobile_routes_issues_immediately_and_reconciles_pull_requests(self):
        workflows = Path(__file__).resolve().parents[1] / "workflows"
        caller = (workflows / "mobile-roadmap.yml").read_text(encoding="utf-8")
        self.assertIn("  issues:\n    types: [opened, closed, reopened]\n  workflow_dispatch:", caller)
        self.assertNotIn("pull_request", caller)
        self.assertIn("number: ${{ inputs.number || '' }}", caller)
        reconcile = (workflows / "roadmap-reconcile.yml").read_text(encoding="utf-8")
        self.assertIn("cron: '8,23,38,53 * * * *'", reconcile)
        for workflow in (caller, reconcile):
            self.assertIn("type: boolean\n        default: true", workflow)
            self.assertIn("github.event_name == 'workflow_dispatch' && inputs.dry_run", workflow)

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
