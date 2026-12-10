#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PARENT_DIR="$(cd "${REPO_ROOT}/.." && pwd)"

# 1. Persist non-interactive shell environment in ~/.bashrc.
if [ -f "${HOME}/.bashrc" ]; then
  sed -i '/case \$- in/,/esac/d' "${HOME}/.bashrc" 2>/dev/null || true
else
  touch "${HOME}/.bashrc"
fi

append_export() {
  local line="$1"
  grep -qxF "$line" "${HOME}/.bashrc" || echo "$line" >> "${HOME}/.bashrc"
}

CHROME_PATH="$(command -v google-chrome || command -v chromium-browser || command -v chromium || true)"
if [ -n "${CHROME_PATH}" ]; then
  append_export "export CHROME_BIN=${CHROME_PATH}"
  export CHROME_BIN="${CHROME_PATH}"
fi

SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
if [ -d "${SDK_DIR}" ]; then
  append_export "export ANDROID_HOME=${SDK_DIR}"
  append_export "export ANDROID_SDK_ROOT=${SDK_DIR}"
  export ANDROID_HOME="${SDK_DIR}"
  export ANDROID_SDK_ROOT="${SDK_DIR}"
fi

# 2. Install required Android SDK platform and build-tools for convey & Conveyance.
SDKM="$(command -v sdkmanager || ls "${SDK_DIR}"/cmdline-tools/*/bin/sdkmanager 2>/dev/null | head -n1 || true)"
if [ -n "${SDKM}" ]; then
  MISSING_PKGS=()
  [ -d "${SDK_DIR}/platforms/android-37.0" ] || MISSING_PKGS+=("platforms;android-37.0")
  [ -d "${SDK_DIR}/build-tools/36.0.0" ] || MISSING_PKGS+=("build-tools;36.0.0")
  [ -d "${SDK_DIR}/build-tools/37.0.0" ] || MISSING_PKGS+=("build-tools;37.0.0")
  if [ "${#MISSING_PKGS[@]}" -gt 0 ]; then
    yes | "${SDKM}" --licenses > /dev/null 2>&1 || true
    "${SDKM}" "${MISSING_PKGS[@]}"
  fi
fi

# 3. Install host tools needed for KMP Hot Reload / Android :hotswap loops.
if command -v apt-get >/dev/null 2>&1; then
  APT_PKGS=()
  command -v entr >/dev/null 2>&1 || APT_PKGS+=(entr)
  command -v xvfb-run >/dev/null 2>&1 || APT_PKGS+=(xvfb)
  if [ "${#APT_PKGS[@]}" -gt 0 ]; then
    if command -v sudo >/dev/null 2>&1; then
      sudo DEBIAN_FRONTEND=noninteractive apt-get update -qq
      sudo DEBIAN_FRONTEND=noninteractive apt-get install -y -qq "${APT_PKGS[@]}"
    else
      DEBIAN_FRONTEND=noninteractive apt-get update -qq
      DEBIAN_FRONTEND=noninteractive apt-get install -y -qq "${APT_PKGS[@]}"
    fi
  fi
fi

# 4. Route Maven Central through Google's official mirror to avoid HTTP 429
# rate limits on shared cloud egress IPs, and defer Gradle Plugin Portal after
# google() + mirror so Android/Central plugins don't hit 303 -> 429 redirects.
mkdir -p "${HOME}/.gradle/init.d"
cat <<'EOF' > "${HOME}/.gradle/init.d/maven-mirrors.gradle"
def mirrorUrl = "https://maven-central.storage-download.googleapis.com/maven2"

def rewriteRepos = { RepositoryHandler repos, boolean deferPortal ->
    repos.all { repo ->
        if (repo instanceof MavenArtifactRepository && repo.url != null) {
            def u = repo.url.toString()
            if (u.startsWith("https://repo.maven.apache.org/maven2") ||
                u.startsWith("https://repo1.maven.org/maven2") ||
                u.startsWith("http://repo.maven.apache.org/maven2") ||
                u.startsWith("http://repo1.maven.org/maven2")) {
                repo.url = URI.create(mirrorUrl)
            }
        }
    }
    if (deferPortal) {
        def portals = repos.findAll { r ->
            r instanceof MavenArtifactRepository && r.url != null &&
            r.url.toString().contains("plugins.gradle.org")
        }
        portals.each { p ->
            repos.remove(p)
            repos.addLast(p)
        }
    }
}

gradle.settingsEvaluated { settings ->
    rewriteRepos(settings.pluginManagement.repositories, true)
    rewriteRepos(settings.dependencyResolutionManagement.repositories, false)
}

gradle.allprojects { proj ->
    proj.buildscript.repositories { repos ->
        rewriteRepos(repos, true)
    }
    proj.repositories { repos ->
        rewriteRepos(repos, false)
    }
    proj.afterEvaluate {
        rewriteRepos(proj.buildscript.repositories, true)
        rewriteRepos(proj.repositories, false)
    }
}
EOF

# 5. Clone sibling repositories alongside convey (idempotent).
clone_sibling() {
  local repo="$1"
  local dir="$2"
  if [ ! -d "${dir}/.git" ]; then
    if command -v gh >/dev/null 2>&1 && gh auth status >/dev/null 2>&1; then
      gh repo clone "${repo}" "${dir}"
    else
      git clone "https://github.com/${repo}.git" "${dir}"
    fi
  fi
}

clone_sibling "HereLiesAz/Conveyance" "${PARENT_DIR}/Conveyance"
clone_sibling "HereLiesAz/convey-web" "${PARENT_DIR}/convey-web"

# 6. Install convey-web npm dependencies and ensure Playwright Chromium is ready.
if [ -f "${PARENT_DIR}/convey-web/package.json" ] && command -v npm >/dev/null 2>&1; then
  if [ ! -d "${PARENT_DIR}/convey-web/node_modules" ]; then
    (cd "${PARENT_DIR}/convey-web" && npm ci --no-audit --no-fund)
  fi
  if [ -f "${PARENT_DIR}/convey-web/scripts/ensure-chromium.mjs" ]; then
    (cd "${PARENT_DIR}/convey-web" && node scripts/ensure-chromium.mjs)
  fi
fi

# 7. Pre-provision the JetBrains Runtime (JBR) required by KMP Compose Hot Reload
# (:dev-app:hotRunJvm) by resolving its configured javaLauncher toolchain.
if ! ls -d "${HOME}/.gradle/jdks"/jetbrains_* >/dev/null 2>&1; then
  TMP_INIT="$(mktemp /tmp/provision-jbr-XXXXXX.gradle)"
  trap 'rm -f "${TMP_INIT}"' EXIT
  cat <<'EOF' > "${TMP_INIT}"
gradle.projectsEvaluated {
    def devApp = rootProject.findProject(":dev-app")
    if (devApp != null) {
        devApp.tasks.register("provisionHotReloadJbr") {
            doLast {
                def t = devApp.tasks.named("hotRunJvm").get()
                def bin = t.javaLauncher.get().executablePath.asFile
                println("Compose Hot Reload JBR ready: ${bin}")
            }
        }
    }
}
EOF
  (cd "${REPO_ROOT}" && ./gradlew -I "${TMP_INIT}" :dev-app:provisionHotReloadJbr --no-daemon)
fi
