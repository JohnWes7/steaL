import json

import pytest
import version_core

LATEST = {
    "versionName": "1.0.0",
    "notes": "### Added\n\n- Update check\n\n### 新增\n\n- 检查更新",
    "downloadUrl": "https://example.cloudfront.net/app-releases/steaL-1.0.0.apk",
    "releaseUrl": "https://github.com/JohnWes7/steaL/releases/tag/v1.0.0",
}


def make_latest_text(payload: object) -> str:
    return json.dumps(payload, ensure_ascii=False)


def test_returns_latest_json_as_is() -> None:
    latest_text = make_latest_text(LATEST)

    response = version_core.get_app_version(lambda: latest_text)

    assert response.status == 200
    assert response.body == latest_text
    assert response.headers["Content-Type"] == "application/json"
    assert response.headers["Cache-Control"] == "public, max-age=300"


def test_allows_extra_fields() -> None:
    # 以后只加字段：老版本 App 会忽略新字段，所以多出来的不算错。
    # Fields are only ever added later; older apps ignore new ones, so extras are not an error.
    payload = dict(LATEST)
    payload["sha256"] = "abc123"
    latest_text = make_latest_text(payload)

    response = version_core.get_app_version(lambda: latest_text)

    assert response.status == 200
    assert response.body == latest_text


def test_is_404_before_the_first_release() -> None:
    response = version_core.get_app_version(lambda: None)

    assert response.status == 404
    assert response.headers["Content-Type"] == "application/problem+json"
    problem = json.loads(response.body)
    assert problem["status"] == 404


def test_is_503_when_storage_is_unreadable() -> None:
    def broken_reader() -> str | None:
        raise OSError("disk gone")

    response = version_core.get_app_version(broken_reader)

    assert response.status == 503
    assert response.headers["Content-Type"] == "application/problem+json"


@pytest.mark.parametrize(
    "latest_text",
    [
        "{not json",
        "[]",
        '"1.0.0"',
        make_latest_text({"versionName": "1.0.0"}),
        make_latest_text({**LATEST, "versionName": 100}),
        make_latest_text({**LATEST, "downloadUrl": None}),
    ],
    ids=["not-json", "array", "string", "missing-fields", "number-field", "null-field"],
)
def test_is_500_when_latest_json_is_not_what_the_app_can_decode(latest_text: str) -> None:
    response = version_core.get_app_version(lambda: latest_text)

    assert response.status == 500
    assert response.headers["Content-Type"] == "application/problem+json"
    assert "Cache-Control" not in response.headers
