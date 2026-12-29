import json
from os import environ

from requests import get


contributors_keys = ['login', 'id', 'name', 'avatar_url', 'html_url', 'contributions']
contributors_url = f'https://api.github.com/repos/{environ["GITHUB_REPOSITORY"]}/contributors'


def filter_keys(entry: dict) -> None:
    """Keep the original order of fields used by the app."""
    for key in list(entry):
        if key not in contributors_keys:
            del entry[key]


def get_latest_contributors() -> list[dict]:
    """Get contributors for the repository named by GITHUB_REPOSITORY."""
    latest_contributors = json.loads(get(contributors_url).text)
    for entry in latest_contributors:
        filter_keys(entry)
    return latest_contributors


if __name__ == '__main__':
    json_format = json.dumps(get_latest_contributors())
    with open('contributors.json', 'w') as file:
        file.write(json_format)
