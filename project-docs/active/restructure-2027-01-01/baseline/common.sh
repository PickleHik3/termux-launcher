# common.sh: read by the scripts here. Where the figures go and what is measured; baseline.md says how to use them.
#   RAW       an empty folder for the figures, outside the repository
#   NEW_APK   the build that is measured, and OLD_APK the one it is held against (arm64, debug, com.termux)
P=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
RAW=${RAW:?set RAW to a folder for the figures, outside the repository}
AD=${AD:-$HOME/.claude/skills/android-control/ad}; A="$AD -s htc"
D=$P/../../../../scripts/app-driver.sh
declare -A APK=([new]=${NEW_APK:-} [old]=${OLD_APK:-})
apks() { local l; for l in new old; do [ -f "${APK[$l]}" ] || { echo "no APK for $l: set NEW_APK and OLD_APK"; exit 1; }; done; }
lease() { $A lease acquire --for 180 "restructure baseline" >/dev/null || { echo "no lease on htc"; exit 1; }; }
