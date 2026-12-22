set dotenv-load     := true
set dotenv-filename := "backend/.env"

set shell         := ["bash", "-uc"]
set windows-shell := ["cmd.exe", "/c"]

backend := "backend"
app     := "app"

img        := "iiitnr-inventory"
tag        := "latest"
prod_image := "localhost/backend_backend:latest"
prev_image := "localhost/backend_backend:previous"
port       := "4000"
uploads := "uploads"

test_db_url := "postgresql://postgres:postgres@localhost:5432/iiitnr_inventory_test"

gradle := if os() == "windows" { ".\\gradlew.bat" } else { "./gradlew" }

default:
    @just --choose

[group('setup')]
install:
    cd {{backend}} && bun install

[group('setup')]
update-deps:
    cd {{backend}} && bun update --latest && bun install
    just test

# Start the backend dev server; optional host port when 4000 is taken (just dev 4005)
[group('dev')]
dev port="4000":
    cd {{backend}} && PORT={{port}} bun run dev

[group('dev')]
up:
    cd {{backend}} && podman compose up -d

[group('dev')]
down:
    cd {{backend}} && podman compose down

[group('dev')]
restart:
    cd {{backend}} && podman compose down && podman compose up -d

[group('dev')]
logs:
    cd {{backend}} && podman compose logs -f

[group('dev')]
db-up:
    cd {{backend}} && podman compose -f compose.db.yaml --profile test up -d

[group('dev')]
db-down:
    cd {{backend}} && podman compose -f compose.db.yaml --profile test down

[group('test')]
test: install
    #!/usr/bin/env bash
    set -euo pipefail
    cd {{backend}}
    trap 'podman compose -f compose.db.yaml --profile test down' EXIT
    podman compose -f compose.db.yaml --profile test up -d
    export TEST_DATABASE_URL="{{test_db_url}}"
    bun test --parallel=1 --only-failures

# Kotlin Multiplatform unit tests (JVM target) — the same suite CI runs.
[group('test')]
app-test:
    cd {{app}} && {{gradle}} :shared:jvmTest

# Compile the Android debug APK (also compiles androidMain, which jvmTest skips).
[group('test')]
app-build:
    cd {{app}} && {{gradle}} :android:assembleDebug

# Build the WasmJs web distribution, exactly as deploy-pages.yml does on main.
[group('test')]
web-build:
    cd {{app}} && {{gradle}} :web:wasmJsBrowserDistribution -Pkotlin.native.ignoreDisabledTargets=true

[group('quality')]
typecheck:
    cd {{backend}} && bun run typecheck

[group('quality')]
lint:
    cd {{backend}} && bun run lint
    cd {{app}} && {{gradle}} ktlintCheck

[group('quality')]
lint-fix:
    cd {{backend}} && bun run lint:fix
    cd {{app}} && {{gradle}} ktlintFormat

[group('quality')]
fmt:
    cd {{backend}} && bun run format
    cd {{app}} && {{gradle}} ktlintFormat

# Fails if anything is not already formatted. Never writes; use `just fmt` to fix.
[group('quality')]
fmt-check:
    cd {{backend}} && bun run format:check
    cd {{app}} && {{gradle}} ktlintCheck

[group('quality')]
detekt:
    cd {{app}} && {{gradle}} detekt

# Everything CI enforces on a PR, except the DB-backed backend tests. Run per commit.
# Steps run concurrently and a passing run prints one line.
[group('quality')]
check-fast *ARGS:
    @./bin/check.sh --fast {{ARGS}}

# Full pre-push gate: check-fast plus the backend test suite, in a throwaway Postgres.
[group('quality')]
check *ARGS:
    @./bin/check.sh {{ARGS}}

# check plus the web bundle deploy-pages ships. Run before merging shared/ or web/ changes.
[group('quality')]
check-full *ARGS:
    @./bin/check.sh --full {{ARGS}}

# Multi-target UI gate: compiles desktop, shared/web WasmJs and Android, runs JVM tests.
[group('quality')]
check-ui:
    cd {{app}} && {{gradle}} ktlintCheck detekt \
      :desktop:compileKotlinJvm :shared:compileKotlinWasmJs \
      :web:compileKotlinWasmJs :android:compileDebugKotlin :shared:jvmTest

[unix]
verify-apk-changelog:
    cd {{app}} && apk="$(find android/build/outputs/apk/debug -name '*.apk' -print -quit)" && test -n "$apk" && unzip -l "$apk" | grep -q 'assets/.*CHANGELOG\.md'

[windows]
verify-apk-changelog:
    cd {{app}} && powershell -NoProfile -Command "$apk = Get-ChildItem android/build/outputs/apk/debug -Filter '*.apk' -Recurse | Select-Object -First 1; if (-not $apk) { exit 1 }; $entries = & tar -tf $apk.FullName; if (-not ($entries -match 'assets/.*CHANGELOG\.md')) { exit 1 }"

[unix]
verify-desktop-runtime:
    cd {{app}} && {{gradle}} :desktop:createRuntimeImage
    cd {{app}} && rel="$(grep -rl '^MODULES=' desktop/build/compose/tmp | sed -n '1p')" && test -n "$rel" && for m in java.base java.desktop java.sql jdk.unsupported; do grep -q -- "$m" "$rel" || { echo "packaged runtime is missing $m"; exit 1; }; done

[windows]
verify-desktop-runtime:
    cd {{app}} && {{gradle}} :desktop:createRuntimeImage
    cd {{app}} && powershell -NoProfile -Command "$f = Get-ChildItem desktop/build/compose/tmp -Recurse -File | Select-String -Pattern '^MODULES=' | Select-Object -First 1; if (-not $f) { exit 1 }; foreach ($m in @('java.base','java.desktop','java.sql','jdk.unsupported')) { if (-not (Select-String -Path $f.Path -Pattern $m -Quiet)) { Write-Host 'packaged runtime is missing' $m; exit 1 } }"

# Sequential equivalent of CI's PR gates, for environments without bash (e.g. Windows).
[group('quality')]
check-seq:
    cd {{backend}} && bun run typecheck
    cd {{backend}} && bun run lint
    cd {{backend}} && bun run format:check
    cd {{backend}} && bun run scripts/generate-schema-docs.ts --check
    cd {{app}} && {{gradle}} ktlintCheck detekt :shared:jvmTest :android:assembleDebug
    @just verify-apk-changelog
    @just verify-desktop-runtime
    @just test

[group('schema')]
gen-schema:
    cd {{backend}} && bun run scripts/generate-schema-docs.ts

[group('schema')]
check-schema:
    cd {{backend}} && bun run scripts/generate-schema-docs.ts --check

# Run the web dev build against the dev backend; optional host port (just web 4005)
web port="4000":
    cd {{app}} && {{gradle}} :web:wasmJsBrowserDevelopmentRun -PappDebug=true -PdevPort={{port}}

# Run the web dev build against any API, e.g. a hosted demo backend
[group('dev')]
web-api apiBaseUrl:
    cd {{app}} && {{gradle}} :web:wasmJsBrowserDevelopmentRun -PapiBaseUrl={{apiBaseUrl}}

# Build a static web bundle that talks to any API, e.g. a hosted demo backend
[group('test')]
web-api-build apiBaseUrl:
    cd {{app}} && {{gradle}} :web:wasmJsBrowserDistribution -Pkotlin.native.ignoreDisabledTargets=true -PapiBaseUrl={{apiBaseUrl}}

# Run the desktop app against the dev backend; optional host port (just desk 4005)
[unix]
desk port="4000":
    cd {{app}} && _JAVA_AWT_WM_NONREPARENTING=1 {{gradle}} desktop:run -PappDebug=true -PdevPort={{port}}

# Run the desktop app against the dev backend; optional host port (just desk 4005)
[windows]
desk port="4000":
    cd {{app}} && {{gradle}} desktop:run -PappDebug=true -PdevPort={{port}}

# Build/install/launch the Android app; optional HOST backend port (just andro 4005)
[unix]
andro port="4000":
    rm -f {{app}}/android/build/outputs/apk/debug/com.iiitnr.inventoryapp-*.apk
    cd {{app}} && {{gradle}} assembleDebug -PappDebug=true
    adb reverse tcp:4000 tcp:{{port}}
    adb install --no-streaming -r {{app}}/android/build/outputs/apk/debug/com.iiitnr.inventoryapp-*.apk
    adb shell am start -n com.iiitnr.inventoryapp.debug/com.iiitnr.inventoryapp.MainActivity

# Build/install/launch the Android app; optional HOST backend port (just andro 4005)
[windows]
andro port="4000":
    del /q {{app}}\android\build\outputs\apk\debug\com.iiitnr.inventoryapp-*.apk 2>nul
    cd {{app}} && {{gradle}} assembleDebug -PappDebug=true
    adb reverse tcp:4000 tcp:{{port}}
    for %%f in ({{app}}\android\build\outputs\apk\debug\com.iiitnr.inventoryapp-*.apk) do adb install --no-streaming -r %%f
    adb shell am start -n com.iiitnr.inventoryapp.debug/com.iiitnr.inventoryapp.MainActivity


[group('container')]
image:
    cd {{backend}} && cp ../VERSION ./VERSION && podman build -t {{img}}:{{tag}} .

[group('container')]
size: image
    podman images {{img}}:{{tag}}
    podman history {{img}}:{{tag}} | head -12

[group('container')]
run:
    cd {{backend}} && podman run --rm --name backend-dev \
      --env-file .env -e PORT={{port}} \
      -p {{port}}:{{port}} \
      -v ./uploads:/app/uploads \
      -v ./private-uploads:/app/private-uploads \
      {{img}}:{{tag}}

[group('container')]
run-ro:
    cd {{backend}} && podman run --rm --name backend-dev-ro \
      --read-only --tmpfs /tmp \
      --env-file .env -e SKIP_SEED=1 -e PORT={{port}} \
      -p {{port}}:{{port}} \
      -v ./uploads:/app/uploads \
      -v ./private-uploads:/app/private-uploads \
      {{img}}:{{tag}}

[group('container')]
seed:
    cd {{backend}} && podman run --rm --env-file .env \
      --entrypoint /usr/local/bin/bun {{img}}:{{tag}} run scripts/seed.ts

[unix]
deploy-web:
    #!/usr/bin/env bash
    set -euo pipefail

    if [[ -z "${GOOGLE_WEB_CLIENT_ID:-}" ]]; then
      echo "ERROR: GOOGLE_WEB_CLIENT_ID not set (check backend/.env)" >&2
      exit 1
    fi

    cd "{{app}}"
    {{gradle}} :web:wasmJsBrowserDistribution -Pkotlin.native.ignoreDisabledTargets=true

    src="web/build/dist/wasmJs/productionExecutable"
    if [[ ! -f "$src/index.html" ]]; then
      echo "ERROR: web build did not produce $src/index.html" >&2
      exit 1
    fi

    mkdir -p /srv/web
    tmp="/srv/web/.deploy.tmp"
    trap 'rm -f -- "$tmp"' EXIT

    # /srv/web is bind-mounted into Caddy, so update its contents in place.
    # Copy new assets first, swap index.html atomically, then remove stale files.
    while IFS= read -r -d '' file; do
      rel="${file#"$src"/}"
      mkdir -p "/srv/web/$(dirname "$rel")"
      cp -a -- "$file" "$tmp"
      mv -f -- "$tmp" "/srv/web/$rel"
    done < <(find "$src" -type f ! -name 'index.html' -print0)

    cp -a -- "$src/index.html" "$tmp"
    mv -f -- "$tmp" /srv/web/index.html

    while IFS= read -r -d '' file; do
      rel="${file#/srv/web/}"
      if [[ ! -e "$src/$rel" ]]; then
        rm -f -- "$file"
      fi
    done < <(find /srv/web -type f -print0)
    find /srv/web -mindepth 1 -type d -empty -delete

    echo "Web app deployed to /srv/web"

# Check everything `deploy` assumes about the host *before* the running container
# is replaced. The backend refuses to boot without the institute UPI details and
# without a proofs directory it can write to, so a missing `.env` entry or a
# root-owned `private-uploads/` would take the site down at recreate time.
[unix]
deploy-check:
    #!/usr/bin/env bash
    set -euo pipefail
    cd "{{backend}}"

    if [ ! -f .env ]; then
      echo "❌ backend/.env is missing — copy .env.example and fill it in"
      exit 1
    fi

    if [ -z "${GOOGLE_WEB_CLIENT_ID:-}" ]; then
      echo "❌ GOOGLE_WEB_CLIENT_ID is empty in backend/.env — the web deploy cannot build"
      exit 1
    fi

    # buildApp() calls getPaymentConfig(), which throws when either is empty.
    ok=1
    for v in UPI_VPA UPI_PAYEE_NAME; do
      if [ -z "${!v:-}" ]; then
        echo "❌ $v is empty in backend/.env — the backend refuses to start without it"
        ok=0
      fi
    done
    if [ "$ok" -ne 1 ]; then
      echo '   set the institute UPI details, then re-run `just deploy`'
      exit 1
    fi

    mkdir -p uploads/images private-uploads/payments

    # The container probes private-uploads/ as uid 65532 at boot, so test the bind
    # mount with the image's own user instead of discovering it after the restart.
    if podman image exists {{prod_image}}; then
      probe() {
        podman run --rm --entrypoint /usr/local/bin/bun \
          -v "$PWD/private-uploads:/app/private-uploads" \
          {{prod_image}} \
          -e 'await Bun.write("/app/private-uploads/payments/.probe","ok"); await Bun.file("/app/private-uploads/payments/.probe").delete()' \
          >/dev/null 2>&1
      }
      if ! probe; then
        echo '❌ private-uploads/ is not writable by uid 65532 inside the container'
        if podman info --format json 2>/dev/null | tr -d ' ' | grep -q '"rootless":true'; then
          echo '   podman is rootless here, so chown inside the user namespace:'
          echo '     podman unshare chown -R 65532:65532 private-uploads'
        else
          echo '   fix it on the host, then re-run `just deploy`:'
          echo "     sudo chown -R 65532:65532 $PWD/private-uploads $PWD/uploads"
        fi
        exit 1
      fi
    else
      echo '… {{prod_image}} does not exist yet — skipping the writability probe'
    fi

    echo '✅ deploy preflight passed'

[unix]
deploy:
    #!/usr/bin/env bash
    set -euo pipefail

    git pull --ff-only
    cp VERSION {{backend}}/VERSION

    just deploy-check

    had_previous=0
    if podman image exists {{prod_image}}; then
      podman tag {{prod_image}} {{prev_image}}
      had_previous=1
    else
      echo "… {{prod_image}} does not exist yet — skipping previous image tag"
    fi

    restore_previous_image() {
      if (( had_previous )); then
        podman tag {{prev_image}} {{prod_image}} || true
      fi
    }

    # Build before switching either live artifact; if either build fails, leave
    # the running backend and the published web bundle untouched.
    if ! podman compose -f {{backend}}/compose.prod.yaml build backend; then
      restore_previous_image
      exit 1
    fi
    if ! just deploy-web; then
      restore_previous_image
      exit 1
    fi

    podman compose -f {{backend}}/compose.prod.yaml up -d --force-recreate --remove-orphans backend caddy
    just verify

[unix]
verify:
    #!/usr/bin/env bash
    set -euo pipefail

    c="$(podman compose -f {{backend}}/compose.prod.yaml ps -q backend | sed -n '1p')"
    if [[ -z "$c" ]]; then
      echo "❌ backend container not found"
      exit 1
    fi

    start=$SECONDS
    healthy=0

    for _ in $(seq 1 30); do
      if podman healthcheck run "$c" >/dev/null 2>&1; then
        healthy=1
        break
      fi
      sleep 2
    done

    if [ "$healthy" -ne 1 ]; then
      echo "❌ backend never became healthy"
      podman logs --tail 50 "$c" || true
      exit 1
    fi
    echo "✅ backend healthy after $((SECONDS - start))s"

    curl -fsS -o /dev/null -w 'site: %{http_code}\n' https://inventory.iiitnr.ac.in/

[unix]
previous:
    #!/usr/bin/env bash
    set -euo pipefail

    if ! podman image exists {{prev_image}}; then
      echo "❌ no previous image ({{prev_image}}) to roll back to" >&2
      exit 1
    fi

    podman tag {{prod_image}} localhost/backend_backend:failed || true
    podman tag {{prev_image}} {{prod_image}}
    podman compose -f {{backend}}/compose.prod.yaml up -d --force-recreate backend
    just verify
    echo "rolled back to $(podman inspect {{prod_image}} --format '{{ "{{" }}.ID{{ "}}" }}' | cut -c1-12)"

[unix]
push: check
    git push

[unix]
release version:
    git push origin main
    gh release create v{{version}} --target main --generate-notes