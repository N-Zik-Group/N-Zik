"""Exercise the weekly contributor export without installed HTTP or HTML packages."""

import json
import os
from pathlib import Path
import runpy
import sys
import unittest
from unittest.mock import Mock, mock_open, patch


SCRIPT = Path(__file__).resolve().parents[1] / "scripts" / "get_developers.py"


class ContributorsTest(unittest.TestCase):
    def test_weekly_export_keeps_only_app_fields_in_response_order(self):
        first = dict(id=14, login="alice", name=None, avatar_url="avatar", html_url="profile", contributions=4)
        second = dict(login="bob", id=11, contributions=1)
        requests = Mock()
        requests.get.return_value.text = json.dumps([
            {"type": "User", **first, "email": "unused"},
            {**second, "extra": True},
        ])
        output = mock_open()
        with patch.dict(sys.modules, {"requests": requests, "bs4": None}), \
                patch.dict(os.environ, GITHUB_REPOSITORY="owner/repo"), \
                patch("builtins.open", output):
            runpy.run_path(str(SCRIPT), run_name="__main__")
        requests.get.assert_called_once_with("https://api.github.com/repos/owner/repo/contributors")
        output.assert_called_once_with("contributors.json", "w")
        output().write.assert_called_once_with(json.dumps([first, second]))
