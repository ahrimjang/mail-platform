#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""오래된 배포 이미지 버전 정리 — ghcr 의 api·worker·front 이미지에서 최근 KEEP 개를 남기고 나머지를 지운다.

기본은 dry-run 이다: 무엇을 남기고 무엇을 지울지 목록만 찍고 아무것도 지우지 않는다.
실제로 지우려면 MODE=delete 로 돌려야 한다(워크플로 .github/workflows/prune-images.yml 참고).
지운 버전으로는 롤백할 수 없다. 되돌릴 방법이 없다.

남기는 것(하나라도 해당하면 지우지 않는다):
  1. `latest` 태그가 붙은 버전 — 운영 서버가 받는 이미지
  2. 태그가 있는 버전 중 최근 KEEP 개(만든 시각 기준) — 롤백 대상
  3. PROTECT 에 적힌 태그가 붙은 버전 — 따로 지켜 둘 롤백 지점
  4. 만든 지 MIN_AGE_DAYS 일이 안 된 버전
  5. 남기는 버전이 가리키는 하위 매니페스트(플랫폼 이미지·빌드 증명) — 태그가 없어도 지우면 이미지가 깨진다

지우는 것: 위에 해당하지 않는 태그 버전과, 그 버전만 가리키던 태그 없는 하위 매니페스트.
어느 버전에도 속하지 않는 태그 없는 버전(고아)은 건드리지 않는다 — 무엇인지 확인할 수 없기 때문이다.

안전장치: 이미지 하나라도 `latest` 를 못 찾거나, 매니페스트를 읽지 못하거나, KEEP 이 5 미만이면
그 이미지는 아무것도 지우지 않고 실패로 끝낸다.

환경 변수: GH_TOKEN(필수), REPOSITORY(owner/name, 필수), MODE(dry-run|delete, 기본 dry-run),
KEEP(기본 20), PROTECT(쉼표로 구분한 태그), MIN_AGE_DAYS(기본 7)
"""
import base64
import datetime
import json
import os
import sys
import urllib.error
import urllib.request

API = "https://api.github.com"
IMAGES = ("api", "worker", "front")
INDEX_TYPES = (
    "application/vnd.oci.image.index.v1+json",
    "application/vnd.docker.distribution.manifest.list.v2+json",
)
ACCEPT_MANIFESTS = ", ".join(INDEX_TYPES + (
    "application/vnd.oci.image.manifest.v1+json",
    "application/vnd.docker.distribution.manifest.v2+json",
))


def api(method, path, token):
    req = urllib.request.Request(API + path, method=method)
    req.add_header("Authorization", "Bearer " + token)
    req.add_header("Accept", "application/vnd.github+json")
    req.add_header("X-GitHub-Api-Version", "2022-11-28")
    with urllib.request.urlopen(req) as res:
        body = res.read()
        return json.loads(body) if body else None


def list_versions(base, token):
    versions, page = [], 1
    while True:
        chunk = api("GET", "%s/versions?per_page=100&page=%d" % (base, page), token)
        versions.extend(chunk)
        if len(chunk) < 100:
            return versions
        page += 1


def child_digests(owner, package, digest, token):
    """이 버전이 이미지 인덱스면 하위 매니페스트의 다이제스트들, 단일 이미지면 빈 목록."""
    req = urllib.request.Request("https://ghcr.io/v2/%s/%s/manifests/%s" % (owner, package, digest))
    req.add_header("Authorization", "Bearer " + base64.b64encode(token.encode()).decode())
    req.add_header("Accept", ACCEPT_MANIFESTS)
    with urllib.request.urlopen(req) as res:
        manifest = json.loads(res.read())
    if manifest.get("mediaType") in INDEX_TYPES or "manifests" in manifest:
        return [m["digest"] for m in manifest.get("manifests", [])]
    return []


def plan_for(owner, package, base, token, keep, protect, min_age_days, now):
    """(남길 버전들, 지울 버전들, 고아로 남겨 둘 버전 수) — 지울 수 없다고 판단하면 예외."""
    versions = list_versions(base, token)
    tags_of = lambda v: v.get("metadata", {}).get("container", {}).get("tags", [])  # noqa: E731
    created = lambda v: datetime.datetime.strptime(v["created_at"][:19], "%Y-%m-%dT%H:%M:%S")  # noqa: E731

    tagged = sorted((v for v in versions if tags_of(v)), key=created, reverse=True)
    if not any("latest" in tags_of(v) for v in tagged):
        raise RuntimeError("latest 태그를 찾지 못했다 — 이 이미지는 건드리지 않는다")

    kept = []
    for i, v in enumerate(tagged):
        tags = tags_of(v)
        young = (now - created(v)).days < min_age_days
        if i < keep or "latest" in tags or young or any(t in protect for t in tags):
            kept.append(v)
    kept_ids = {v["id"] for v in kept}
    doomed = [v for v in tagged if v["id"] not in kept_ids]

    # 남기는 버전이 가리키는 하위 매니페스트는 반드시 남긴다
    kept_children = set()
    for v in kept:
        kept_children.update(child_digests(owner, package, v["name"], token))
    doomed_children = set()
    for v in doomed:
        doomed_children.update(child_digests(owner, package, v["name"], token))
    removable_children = doomed_children - kept_children

    untagged = [v for v in versions if not tags_of(v)]
    child_versions = [v for v in untagged if v["name"] in removable_children]
    orphans = [v for v in untagged if v["name"] not in kept_children and v["name"] not in doomed_children]
    return kept, doomed, child_versions, orphans


def main():
    token = os.environ.get("GH_TOKEN", "")
    repository = os.environ.get("REPOSITORY", "")
    mode = os.environ.get("MODE", "dry-run").strip().lower() or "dry-run"
    keep = int(os.environ.get("KEEP", "20") or "20")
    min_age_days = int(os.environ.get("MIN_AGE_DAYS", "7") or "7")
    protect = {t.strip() for t in os.environ.get("PROTECT", "").split(",") if t.strip()}
    if not token or "/" not in repository:
        sys.exit("GH_TOKEN 과 REPOSITORY(owner/name) 가 필요하다")
    if mode not in ("dry-run", "delete"):
        sys.exit("MODE 는 dry-run 또는 delete 여야 한다: %r" % mode)
    if keep < 5:
        sys.exit("KEEP 은 5 이상이어야 한다(롤백 여유) — 지금 값: %d" % keep)

    owner, name = repository.split("/", 1)
    owner_kind = api("GET", "/users/" + owner, token).get("type")
    scope = "/orgs/" + owner if owner_kind == "Organization" else "/users/" + owner
    now = datetime.datetime.utcnow()
    print("모드: %s · 보관 %d개 · 최소 보관 %d일 · 보호 태그: %s"
          % (mode, keep, min_age_days, ", ".join(sorted(protect)) or "(없음)"))

    failed = False
    for image in IMAGES:
        package = "%s-%s" % (name, image)
        base = "%s/packages/container/%s" % (scope, package)
        print("\n== %s" % package)
        try:
            kept, doomed, children, orphans = plan_for(owner, package, base, token, keep, protect, min_age_days, now)
        except (RuntimeError, urllib.error.URLError, KeyError, ValueError) as e:
            print("  건너뜀(아무것도 지우지 않음): %s" % e)
            failed = True
            continue
        tags = lambda v: ",".join(t[:12] for t in v["metadata"]["container"]["tags"])  # noqa: E731
        print("  남김 %d개 — 가장 최근: %s (%s)" % (len(kept), tags(kept[0]), kept[0]["created_at"][:10]))
        print("  지움 %d개 + 그 하위 매니페스트 %d개 · 손대지 않는 고아 버전 %d개"
              % (len(doomed), len(children), len(orphans)))
        for v in doomed:
            print("    - %s  %s" % (v["created_at"][:10], tags(v)))
        if mode != "delete":
            continue
        for v in doomed + children:
            try:
                api("DELETE", "%s/versions/%d" % (base, v["id"]), token)
            except urllib.error.HTTPError as e:
                print("  삭제 실패 id=%d: HTTP %d" % (v["id"], e.code))
                failed = True
        print("  삭제 요청 완료")

    if mode != "delete":
        print("\ndry-run 이라 아무것도 지우지 않았다. 지우려면 MODE=delete 로 다시 실행한다(되돌릴 수 없다).")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
