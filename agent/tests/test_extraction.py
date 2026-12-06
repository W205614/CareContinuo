import asyncio
import json

import pytest
from httpx import ASGITransport, AsyncClient, Client, MockTransport, Response
from openai import OpenAI

from app.extraction import GptExtraction, Job
from model_fixture import app


def test_extraction_leaves_output_token_budget_to_the_provider():
    excerpt = "安排 2099-12-05 门诊复诊"
    extraction = {
        "candidates": [{
            "kind": "REVISIT", "title": "门诊复诊", "instructions": excerpt,
            "dueDate": "2099-12-05", "references": [{"segmentId": 11, "quote": excerpt}],
        }],
        "conflicts": [],
    }

    def respond(request):
        assert "max_output_tokens" not in json.loads(request.content)
        return Response(200, json={
            "model": "test-model", "status": "completed", "output": [{
                "type": "message", "id": "msg_test", "role": "assistant", "status": "completed", "content": [{
                    "type": "output_text", "text": json.dumps(extraction), "annotations": [],
                }],
            }],
        })

    job = Job.model_validate({"jobId": 1, "sourceVersion": 1, "fragments": [
        {"id": 11, "versionId": 2, "pageNumber": None, "lineNumber": 1, "excerpt": excerpt},
    ]})
    with OpenAI(api_key="test", http_client=Client(transport=MockTransport(respond))) as client:
        result = GptExtraction(client, "test-model").extract(job)
    assert result.candidates[0].references[0].quote == excerpt


@pytest.mark.parametrize(("marker", "status", "expected"), [
    ("", 200, "fixture"),
    ("[conflict]", 200, "fixture"),
    ("[unsupported]", 422, "MODEL_SOURCE_MISMATCH"),
    ("[timeout]", 504, "MODEL_TIMEOUT"),
])
def test_source_validation_at_the_agent_boundary(marker, status, expected):
    async def extract():
        async with AsyncClient(transport=ASGITransport(app), base_url="http://test") as client:
            return await client.post("/internal/v1/followup-drafts", json={
                "jobId": 1, "sourceVersion": 1, "fragments": [
                    {"id": 11, "versionId": 2, "pageNumber": None, "lineNumber": 1,
                     "excerpt": f"{marker} 安排 2099-12-05 门诊复诊"},
                    {"id": 22, "versionId": 3, "pageNumber": 1, "lineNumber": 2,
                     "excerpt": "安排 2099-12-06 门诊复诊"},
                ],
            })

    response = asyncio.run(extract())
    assert response.status_code == status
    data = response.json()
    assert data["model" if status == 200 else "detail"] == expected
    if marker == "[conflict]":
        assert {reference["segmentId"] for reference in data["conflicts"][0]["references"]} == {11, 22}
