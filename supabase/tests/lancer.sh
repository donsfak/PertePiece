#!/usr/bin/env bash
# Teste les migrations dans un PostgreSQL jetable (Docker). Ne touche jamais la base réelle.
set -euo pipefail
cd "$(dirname "$0")/.."

conteneur=$(docker run --detach --rm --env POSTGRES_PASSWORD=test postgres:16)
trap 'docker stop "$conteneur" >/dev/null' EXIT

# Par TCP : pendant l'initialisation, le serveur provisoire n'écoute que sur le socket local.
pret=
for _ in $(seq 60); do
  if docker exec "$conteneur" pg_isready --quiet --host 127.0.0.1 --username postgres; then
    pret=oui
    break
  fi
  sleep 1
done
if [ -z "$pret" ]; then
  echo 'PostgreSQL n’a pas démarré' >&2
  exit 1
fi

for fichier in tests/00_schema_initial.sql migrations/*.sql \
  tests/01_outils.sql tests/photos_privees.sql tests/statuts.sql; do
  echo "== $fichier"
  docker exec --interactive "$conteneur" \
    psql --username postgres --set ON_ERROR_STOP=1 --quiet --tuples-only --no-align <"$fichier"
done
