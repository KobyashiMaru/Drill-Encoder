#!/bin/sh
# Installs the marking tool (CVAT 2.87.0) into the drill library, reachable from this computer only.
# It downloads the source of CVAT and, at the first start, about 7 GB of Docker images.
# Run it again to start CVAT after it was stopped.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
library=${DRILL_LIBRARY:-$here/../../Drill-Library}
mkdir -p "$library/rifle/data/share"
cvat=$library/rifle/cvat
[ -d "$cvat/.git" ] || git clone --depth 1 --branch v2.87.0 https://github.com/cvat-ai/cvat.git "$cvat"
cp "$here/cvat/docker-compose.override.yml" "$cvat/"
cd "$cvat"
docker compose up -d
# the dashboard and the workers that marking does not use, to save memory
docker compose stop cvat_grafana cvat_worker_annotation cvat_worker_quality_reports cvat_worker_consensus cvat_worker_webhooks

cat <<'END'

CVAT runs at http://localhost:8080 . The first time, make your account (you choose the password):

    docker exec -it cvat_server bash -ic 'python3 ~/manage.py createsuperuser'

To stop it:  docker compose stop   (in rifle/cvat of the drill library)
END
