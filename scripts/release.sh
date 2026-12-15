#!/usr/bin/env bash
# Publishes the current commit as a GitHub release that Obtainium can install.
# Builds locally on purpose: the signing key never leaves this machine.
#
#   scripts/release.sh                 notes = commit subjects since the previous tag
#   scripts/release.sh notes.md        notes from a file
#   scripts/release.sh --dry-run       build and verify only, publish nothing
set -euo pipefail
cd "$(dirname "$0")/.."

# Every release must carry this certificate, otherwise phones refuse the update.
CERT_SHA256=e178cc4039d23e70eaa7a28459fcd7955bc6f848f5330e786562f5819f3d632d

die() { echo "ERROR: $*" >&2; exit 1; }

dry_run=false
notes_file=
case "${1:-}" in
    --dry-run) dry_run=true ;;
    '') ;;
    *) notes_file=$1; [[ -f $notes_file ]] || die "no such file: $notes_file" ;;
esac

gradle_value() { sed -nE "s/^ *$1 = \"?([^\"]+)\"?\$/\1/p" app/build.gradle.kts; }
version=$(gradle_value versionName)
code=$(gradle_value versionCode)
tag="v$version"
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "could not read versionName"
[[ $code =~ ^[0-9]+$ ]] || die "could not read versionCode"

[[ -f keystore.properties ]] || die "keystore.properties is missing, the APK would be unsigned"
if ! $dry_run; then
    [[ -z $(git status --porcelain) ]] || die "uncommitted changes"
    [[ $(git branch --show-current) == main ]] || die "releases are made from main"
    gh auth status >/dev/null 2>&1 || die "log in first: gh auth login"
    git fetch --quiet --tags origin
    git rev-parse -q --verify "refs/tags/$tag" >/dev/null && die "tag $tag already exists, bump versionName"
    # an unchanged versionCode would leave the phone thinking there is nothing to install
    if prev=$(git describe --tags --abbrev=0 --match 'v*' 2>/dev/null); then
        prev_code=$(git show "$prev:app/build.gradle.kts" | sed -nE 's/^ *versionCode = ([0-9]+)$/\1/p')
        (( code > prev_code )) || die "versionCode $code must be greater than $prev_code from $prev"
    fi
fi

./gradlew --quiet clean testDebugUnitTest assembleRelease

built=app/build/outputs/apk/release/app-release.apk
sdk=${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties)}
apksigner=$(ls -d "$sdk"/build-tools/*/apksigner | sort -V | tail -1)
"$apksigner" verify --print-certs "$built" | grep -q "SHA-256 digest: $CERT_SHA256" \
    || die "the APK is signed with a different key than the installed versions"

mkdir -p dist
apk="dist/Ember-$version.apk"
cp "$built" "$apk"
echo "Ready: $apk ($version, build $code)"
$dry_run && exit 0

if [[ -z $notes_file ]]; then
    notes_file=$(mktemp)
    trap 'rm -f "$notes_file"' EXIT
    git log --no-merges --format='- %s' "${prev:+$prev..}HEAD" > "$notes_file"
fi

git tag -a "$tag" -m "Ember $version"
git push --quiet origin main "$tag"
gh release create "$tag" "$apk" --verify-tag --title "Ember $version" --notes-file "$notes_file"
