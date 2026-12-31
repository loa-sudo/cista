#!/usr/bin/env bash
# Cista. v1.2.0 — Independent Opaque-Box 4-Tier E2E Test & Release APK Verification Runner
# Reference: TEST_INFRA.md § 3
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

DEFAULT_INIT_SCRIPT="/home/antigravity/.gemini/jetski/brain/v1/default/jetski_remote_agents_3p_devbox/2a451e72-5dbc-47c2-bfac-88fd5a0dfb45/scratch/mirror.init.gradle.kts"
DEFAULT_APK_PATH="$REPO_ROOT/app/build/outputs/apk/release/app-release.apk"

TIER="all"
SKIP_APK=false
APK_PATH="$DEFAULT_APK_PATH"
INIT_SCRIPT="$DEFAULT_INIT_SCRIPT"
INIT_SCRIPT_EXPLICIT=false
ONLINE=false

usage() {
  cat <<'EOF'
Usage: scripts/run_e2e_suite.sh [OPTIONS]

Runs the Cista. v1.2.0 independent opaque-box 4-tier E2E test suite and
Release APK binary verification gate.

Options:
  --tier <1|2|3|4|apk|all>   Target tier to execute (default: all).
                             'all' runs Tier 1 -> Tier 2 -> Tier 3 -> Tier 4 -> APK Gate sequentially (fail-fast).
                             'apk' runs only the Release APK Binary Verification Gate.
  --skip-apk                 Skip binary app-release.apk verification (pre-M6 intermediate checks only).
                             Passes -Dcista.e2e.skipApkBinary=true to Tier 4 and skips the shell APK gate.
  --apk <path>               Explicit path to release APK (default: app/build/outputs/apk/release/app-release.apk).
  --init-script <path>       Override Gradle mirror init script path.
  --online                   Omit Gradle --offline flag (default: --offline enabled).
  -h, --help                 Show this help text and exit 0.

Exit Codes:
  0  All selected tiers and enabled gates passed (failures=0, errors=0, skipped=0).
  1  One or more E2E test tiers failed (or 0 tests / skipped tests detected).
  2  Invalid CLI usage or arguments.
  3  Missing prerequisite (gradlew, aapt2/apksigner, init script, or missing release APK).
  4  Release APK binary verification gate failed.
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --tier)
      if [[ $# -lt 2 || -z "${2:-}" ]]; then
        echo "ERROR: --tier requires an argument (1|2|3|4|apk|all)." >&2
        usage >&2
        exit 2
      fi
      TIER="$2"
      shift 2
      ;;
    --skip-apk)
      SKIP_APK=true
      shift
      ;;
    --apk)
      if [[ $# -lt 2 || -z "${2:-}" ]]; then
        echo "ERROR: --apk requires a file path argument." >&2
        usage >&2
        exit 2
      fi
      APK_PATH="$2"
      shift 2
      ;;
    --init-script)
      if [[ $# -lt 2 || -z "${2:-}" ]]; then
        echo "ERROR: --init-script requires a file path argument." >&2
        usage >&2
        exit 2
      fi
      INIT_SCRIPT="$2"
      INIT_SCRIPT_EXPLICIT=true
      shift 2
      ;;
    --online)
      ONLINE=true
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "ERROR: Unknown argument: $1" >&2
      usage >&2
      exit 2
      ;;
  esac
done

case "$TIER" in
  1|2|3|4|apk|all) ;;
  *)
    echo "ERROR: Invalid --tier value '$TIER'. Expected one of: 1, 2, 3, 4, apk, all." >&2
    usage >&2
    exit 2
    ;;
esac

if [[ "$TIER" == "apk" && "$SKIP_APK" == "true" ]]; then
  echo "ERROR: --tier apk cannot be combined with --skip-apk." >&2
  exit 2
fi

if [[ "$INIT_SCRIPT_EXPLICIT" == "true" && ! -f "$INIT_SCRIPT" ]]; then
  echo "ERROR: Specified Gradle init script not found: $INIT_SCRIPT" >&2
  exit 3
fi

resolve_build_tools_dir() {
  local sdk_dir="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  if [[ -z "$sdk_dir" && -f "$REPO_ROOT/local.properties" ]]; then
    sdk_dir="$(grep -E '^sdk\.dir=' "$REPO_ROOT/local.properties" | head -n1 | cut -d= -f2- | tr -d '\r' || true)"
  fi
  if [[ -z "$sdk_dir" && -d "/opt/android-sdk" ]]; then
    sdk_dir="/opt/android-sdk"
  fi
  if [[ -n "$sdk_dir" && -d "$sdk_dir/build-tools" ]]; then
    local ver_dir
    while IFS= read -r ver_dir; do
      if [[ -x "$ver_dir/aapt2" && -x "$ver_dir/apksigner" ]]; then
        echo "$ver_dir"
        return 0
      fi
    done < <(find "$sdk_dir/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V -r)
  fi
  return 1
}

verify_junit_xml_for_tier() {
  local tier="$1"
  local results_dir="$REPO_ROOT/app/build/test-results/testDebugUnitTest"
  python3 - "$results_dir" "$tier" <<'PY'
import glob
import os
import sys
import xml.etree.ElementTree as ET

results_dir = sys.argv[1]
tier = sys.argv[2]
pattern = os.path.join(results_dir, f"TEST-com.cista.app.e2e.tier{tier}.*.xml")
files = sorted(glob.glob(pattern))

if not files:
    print(f"ERROR: No JUnit XML reports found for Tier {tier} matching {pattern}", file=sys.stderr)
    sys.exit(1)

total_tests = 0
total_failures = 0
total_errors = 0
total_skipped = 0

for path in files:
    try:
        root = ET.parse(path).getroot()
    except Exception as exc:
        print(f"ERROR: Failed to parse JUnit XML {path}: {exc}", file=sys.stderr)
        sys.exit(1)
    total_tests += int(root.attrib.get("tests", "0"))
    total_failures += int(root.attrib.get("failures", "0"))
    total_errors += int(root.attrib.get("errors", "0"))
    total_skipped += int(root.attrib.get("skipped", "0"))

print(
    f"[Tier {tier}] JUnit XML summary: files={len(files)}, tests={total_tests}, "
    f"failures={total_failures}, errors={total_errors}, skipped={total_skipped}"
)

if total_tests <= 0:
    print(f"ERROR: Tier {tier} executed 0 tests (check -PincludeE2eTests=true and filter).", file=sys.stderr)
    sys.exit(1)
if total_failures > 0 or total_errors > 0 or total_skipped > 0:
    print(
        f"ERROR: Tier {tier} gate failed (failures={total_failures}, errors={total_errors}, skipped={total_skipped}).",
        file=sys.stderr,
    )
    sys.exit(1)
PY
}

run_tier() {
  local tier="$1"
  local gradlew="$REPO_ROOT/gradlew"
  if [[ ! -x "$gradlew" ]]; then
    echo "ERROR: Missing executable Gradle wrapper: $gradlew" >&2
    exit 3
  fi

  local results_dir="$REPO_ROOT/app/build/test-results/testDebugUnitTest"
  if [[ -d "$results_dir" ]]; then
    rm -f "$results_dir"/TEST-com.cista.app.e2e.tier"${tier}".*.xml
  fi

  local gradle_args=()
  if [[ -f "$INIT_SCRIPT" ]]; then
    gradle_args+=(--init-script "$INIT_SCRIPT")
  fi
  gradle_args+=(
    :app:testDebugUnitTest
    --rerun
    -PincludeE2eTests=true
    "-Dcista.repoRoot=$REPO_ROOT"
    "-Dcista.releaseApk=$APK_PATH"
  )
  if [[ "$SKIP_APK" == "true" ]]; then
    gradle_args+=("-Dcista.e2e.skipApkBinary=true")
  fi
  gradle_args+=(--tests "com.cista.app.e2e.tier${tier}.*")
  if [[ "$ONLINE" != "true" ]]; then
    gradle_args+=(--offline)
  fi

  echo "=================================================================="
  echo "Running E2E Tier ${tier} (com.cista.app.e2e.tier${tier}.*)"
  echo "=================================================================="
  if ! (cd "$REPO_ROOT" && ./gradlew "${gradle_args[@]}"); then
    echo "ERROR: Gradle execution failed for Tier ${tier}." >&2
    verify_junit_xml_for_tier "$tier" || true
    exit 1
  fi

  verify_junit_xml_for_tier "$tier"
}

run_apk_gate() {
  echo "=================================================================="
  echo "Running Release APK Binary Verification Gate"
  echo "APK: $APK_PATH"
  echo "=================================================================="

  # Check 1: Existence & Size (> 1 MiB)
  if [[ ! -f "$APK_PATH" ]]; then
    echo "ERROR: Release APK not found at: $APK_PATH" >&2
    exit 3
  fi

  local build_tools_dir
  if ! build_tools_dir="$(resolve_build_tools_dir)"; then
    echo "ERROR: Could not locate Android SDK build-tools containing executable aapt2 and apksigner." >&2
    exit 3
  fi

  local aapt2_bin="$build_tools_dir/aapt2"
  local apksigner_bin="$build_tools_dir/apksigner"
  local zipalign_bin="$build_tools_dir/zipalign"
  if [[ ! -x "$zipalign_bin" ]]; then
    echo "ERROR: Missing executable zipalign in $build_tools_dir" >&2
    exit 3
  fi
  if ! command -v unzip >/dev/null 2>&1; then
    echo "ERROR: Missing required 'unzip' binary on PATH." >&2
    exit 3
  fi

  local failures=0
  fail_check() {
    echo "FAIL [APK Gate]: $1" >&2
    failures=$((failures + 1))
  }
  pass_check() {
    echo "PASS [APK Gate]: $1"
  }

  local apk_bytes
  apk_bytes="$(wc -c < "$APK_PATH" | tr -d '[:space:]')"
  if (( apk_bytes <= 1048576 )); then
    fail_check "APK size ($apk_bytes bytes) is <= 1 MiB (1048576 bytes)."
  else
    pass_check "Existence & size OK ($apk_bytes bytes > 1 MiB)."
  fi

  # Check 2: Cryptographic Signature (apksigner verify --verbose --print-certs)
  local prev_failures=$failures
  local signer_out=""
  if ! signer_out="$("$apksigner_bin" verify --verbose --print-certs "$APK_PATH" 2>&1)"; then
    fail_check "apksigner verify exited non-zero: $signer_out"
  else
    if ! grep -q "Verifies" <<<"$signer_out"; then
      fail_check "apksigner output missing 'Verifies'."
    fi
    if ! grep -q "Verified using v2 scheme (APK Signature Scheme v2): true" <<<"$signer_out"; then
      fail_check "APK Signature Scheme v2 not verified."
    fi
    if grep -qi "CN=Android Debug" <<<"$signer_out"; then
      fail_check "APK is signed with debug certificate (CN=Android Debug)."
    fi
    if (( failures == prev_failures )); then
      pass_check "Cryptographic signature verified (v2 scheme, non-debug certificate)."
    fi
  fi

  # Check 3: Badging (aapt2 dump badging)
  prev_failures=$failures
  local badging_out=""
  if ! badging_out="$("$aapt2_bin" dump badging "$APK_PATH" 2>&1)"; then
    fail_check "aapt2 dump badging failed: $badging_out"
  else
    grep -q "package: name='com.cista.app'" <<<"$badging_out" || fail_check "Badging package name is not 'com.cista.app'."
    grep -q "versionCode='3'" <<<"$badging_out" || fail_check "Badging versionCode is not '3'."
    grep -q "versionName='1.2.0'" <<<"$badging_out" || fail_check "Badging versionName is not '1.2.0'."
    grep -q "minSdkVersion:'26'" <<<"$badging_out" || fail_check "Badging minSdkVersion is not '26'."
    grep -q "targetSdkVersion:'35'" <<<"$badging_out" || fail_check "Badging targetSdkVersion is not '35'."
    grep -q "application-label:'Cista.'" <<<"$badging_out" || fail_check "Badging application-label is not 'Cista.'."
    grep -q "launchable-activity: name='com.cista.app.MainActivity'" <<<"$badging_out" || fail_check "Badging launchable-activity is not 'com.cista.app.MainActivity'."
    if grep -qE '^application-debuggable$' <<<"$badging_out"; then
      fail_check "Badging contains 'application-debuggable' (must be non-debuggable release)."
    fi
    if (( failures == prev_failures )); then
      pass_check "Badging contract verified (com.cista.app v1.2.0 code=3 minSdk=26 targetSdk=35 non-debuggable)."
    fi
  fi

  # Check 4: Merged Manifest (aapt2 dump xmltree)
  prev_failures=$failures
  local manifest_tree=""
  if ! manifest_tree="$("$aapt2_bin" dump xmltree "$APK_PATH" --file AndroidManifest.xml 2>&1)"; then
    fail_check "aapt2 dump xmltree AndroidManifest.xml failed: $manifest_tree"
  else
    if grep -qiE 'android:debuggable.*=(true|0xffffffff|0x1)' <<<"$manifest_tree"; then
      fail_check "Merged AndroidManifest.xml has android:debuggable=true."
    fi
    if grep -q 'com.google.mlkit.common.internal.MlKitInitProvider' <<<"$manifest_tree"; then
      fail_check "Merged AndroidManifest.xml still contains com.google.mlkit.common.internal.MlKitInitProvider."
    fi
    if grep -q 'androidx.work.WorkManagerInitializer' <<<"$manifest_tree"; then
      fail_check "Merged AndroidManifest.xml still contains androidx.work.WorkManagerInitializer."
    fi
    if ! grep -q 'com.cista.app.fileprovider' <<<"$manifest_tree"; then
      fail_check "Merged AndroidManifest.xml missing com.cista.app.fileprovider."
    fi
    if ! grep -qiE 'android:allowBackup.*=(false|\(type 0x12\)0x0|0x0)' <<<"$manifest_tree"; then
      fail_check "Merged AndroidManifest.xml does not disable android:allowBackup."
    fi
    if (( failures == prev_failures )); then
      pass_check "Merged AndroidManifest.xml hygiene verified (lazy ML Kit & WorkManager, allowBackup=false, FileProvider)."
    fi
  fi

  # Check 5: Alignment & Packaging Hygiene (zipalign -c 4 + unzip -l)
  if ! "$zipalign_bin" -c 4 "$APK_PATH" >/dev/null 2>&1; then
    fail_check "APK failed 4-byte alignment verification (zipalign -c 4)."
  else
    pass_check "APK 4-byte zipalign verified."
  fi

  prev_failures=$failures
  local zip_listing=""
  if ! zip_listing="$(unzip -l "$APK_PATH" 2>&1)"; then
    fail_check "unzip -l failed on APK: $zip_listing"
  else
    grep -qE '[[:space:]]classes\.dex$' <<<"$zip_listing" || fail_check "APK missing classes.dex."
    grep -qE '[[:space:]]AndroidManifest\.xml$' <<<"$zip_listing" || fail_check "APK missing AndroidManifest.xml."

    local ttf_count
    ttf_count="$(grep -cE '[[:space:]]res/.*\.ttf$' <<<"$zip_listing" || true)"
    if (( ttf_count < 2 )); then
      fail_check "APK bundles only $ttf_count .ttf fonts under res/ (expected >= 2)."
    fi

    if grep -qiE '(\.jks|\.keystore|keystore\.properties|\.agents(/|$))' <<<"$zip_listing"; then
      fail_check "APK contains forbidden secret or workspace artifact entries (.jks/.keystore/keystore.properties/.agents)."
    fi
    if (( failures == prev_failures )); then
      pass_check "APK packaging hygiene verified (classes.dex, AndroidManifest.xml, $ttf_count bundled .ttf fonts, 0 secret leaks)."
    fi
  fi

  # Check 6: Audit Summary
  local dex_count
  dex_count="$(grep -cE '[[:space:]]classes[0-9]*\.dex$' <<<"$zip_listing" || true)"
  local apk_sha256="unavailable"
  if command -v sha256sum >/dev/null 2>&1; then
    apk_sha256="$(sha256sum "$APK_PATH" | awk '{print $1}')"
  fi
  echo "------------------------------------------------------------------"
  echo "APK Audit Summary:"
  echo "  Path:      $APK_PATH"
  echo "  Bytes:     $apk_bytes"
  echo "  DEX count: $dex_count"
  echo "  SHA-256:   $apk_sha256"
  echo "------------------------------------------------------------------"

  if (( failures > 0 )); then
    echo "ERROR: Release APK Binary Verification Gate FAILED with $failures check failure(s)." >&2
    exit 4
  fi
  echo "SUCCESS: Release APK Binary Verification Gate PASSED (all 6 checks)."
}

case "$TIER" in
  1|2|3|4)
    run_tier "$TIER"
    ;;
  apk)
    run_apk_gate
    ;;
  all)
    run_tier 1
    run_tier 2
    run_tier 3
    run_tier 4
    if [[ "$SKIP_APK" == "true" ]]; then
      echo "NOTICE: Skipping Release APK Binary Verification Gate due to --skip-apk."
    else
      run_apk_gate
    fi
    echo "ALL SELECTED E2E GATES PASSED SUCCESSFULLY."
    ;;
esac
