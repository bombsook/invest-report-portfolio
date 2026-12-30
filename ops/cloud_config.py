"""Render Scheduler job and Monitoring policy request bodies. No network operations."""
import argparse
import json
import os
from urllib.parse import urlparse


def configuration(project, service_url, channel, key):
    parsed = urlparse(service_url)
    if (parsed.scheme != "https" or not parsed.hostname or
            not parsed.hostname.endswith(".run.app") or parsed.netloc != parsed.hostname
            or parsed.query or parsed.fragment or parsed.path not in ("", "/")):
        raise ValueError("Expected Cloud Run HTTPS service origin")
    if len(key) < 16:
        raise ValueError("Configure OPS_SCHEDULER")
    job = {
        "name": f"projects/{project}/locations/asia-northeast3/jobs/invest-report-close",
        "schedule": "30 13,16 * * MON-FRI",
        "timeZone": "America/New_York",
        "attemptDeadline": "240s",
        "httpTarget": {
            "uri": service_url.rstrip("/") + "/api/ops/run",
            "httpMethod": "POST",
            "headers": {"X-Report-Key": key},
        },
    }
    policy = {
        "displayName": "InvestReport market collection failed",
        "combiner": "OR",
        "conditions": [{
            "displayName": "Collection failed after retries",
            "conditionMatchedLog": {
                "filter": ('resource.type="cloud_run_revision" AND '
                           'resource.labels.service_name="invest-report" AND '
                           'textPayload=~"market_job .* (SOURCE_ERROR|TIMEOUT|INVALID_DATA)"')
            },
        }],
        "alertStrategy": {"notificationRateLimit": {"period": "300s"}, "autoClose": "1800s"},
        "notificationChannels": [channel],
    }
    return job, policy


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("project")
    parser.add_argument("url")
    parser.add_argument("channel")
    parser.add_argument("resource", choices=("job", "policy", "check"))
    args = parser.parse_args()
    check = args.resource == "check"
    job, policy = configuration(args.project, args.url, args.channel,
                                "placeholder-not-a-secret" if check or args.resource == "policy"
                                else os.environ["OPS_SCHEDULER"])
    if check:
        assert job["httpTarget"]["uri"].endswith("/api/ops/run")
        assert policy["conditions"][0]["conditionMatchedLog"]["filter"]
        print("Cloud configuration shape OK (offline)")
    else:
        # Pipe job JSON directly into an authorized deployment tool. Never log or commit it.
        print(json.dumps(job if args.resource == "job" else policy))
