#!/usr/bin/env bash
set -euo pipefail
root=$(cd -- "$(dirname -- "$0")/.." && pwd)
cli=${PYTHON_KOTLIN_ANTLR:-"$root/../python-kotlin-antlr/build/local-python-proof/python-kotlin-antlr.kexe"}
source_root="$root/tmp/httpx2-2.18.0/httpx2"
output_root="$root/src/common/commonMain/kotlin"
provenance_prefix="upstream-python: httpx2 v2.18.0 httpx2-2.18.0/httpx2/"
modules=(
    __init__.py
    __version__.py
    _alias.py
    _api.py
    _auth.py
    _client.py
    _config.py
    _content.py
    _cookies.py
    _decoders.py
    _exceptions.py
    _main.py
    _models.py
    _multipart.py
    _sse.py
    _status_codes.py
    _transports/__init__.py
    _transports/asgi.py
    _transports/base.py
    _transports/default.py
    _transports/mock.py
    _transports/wsgi.py
    _types.py
    _urlparse.py
    _urls.py
    _utils.py
    websockets/__init__.py
    websockets/_api.py
    websockets/_exceptions.py
    websockets/_ping.py
    websockets/_transport.py
)
module=
check=false
while (($#)); do
    case $1 in
        --check) check=true; shift ;;
        --module)
            if [[ -z ${2:-} ]]; then
                echo 'Usage: regenerate-python.sh [--check] [--module <Python module>]' >&2
                exit 2
            fi
            found=false
            for m in "${modules[@]}"; do
                if [[ $m == "$2" ]]; then found=true; break; fi
            done
            $found || { echo "Unknown httpx2 module: $2" >&2; exit 2; }
            module=$2; shift 2 ;;
        *) echo 'Usage: regenerate-python.sh [--check] [--module <Python module>]' >&2; exit 2 ;;
    esac
done
mkdir -p "$root/build"
scratch=$(mktemp -d "$root/build/regenerate-python.XXXXXXXX")
trap 'rm -rf -- "$scratch"' EXIT
"$cli" plan-modules io.github.kotlinmania.httpx2 "${modules[@]}" > "$scratch/layout"
selected_outputs=()
while IFS=$'\t' read -r input package output kind; do
    [[ "$kind" == source ]] || { echo "Stub emission is not supported: $input" >&2; exit 2; }
    mkdir -p "$scratch/${output%/*}"
    if [[ -z $module || $module == "$input" ]]; then
        selected_outputs+=("$input"$'\t'"$output")
    fi
done < "$scratch/layout"
(("${#selected_outputs[@]}" > 0))
"$cli" translate-batch \
    --package-prefix io.github.kotlinmania.httpx2 \
    --source-root "$source_root" \
    --external-root "anyio:io.github.kotlinmania.anyio=$root/../kmpy-anyio/tmp/anyio-4.16.0/src/anyio" \
    --external-root "httpcore2:io.github.kotlinmania.httpcore2=$root/../kmpy-httpcore2/tmp/httpcore2-2.18.0/httpcore2" \
    --external-root "idna:io.github.kotlinmania.idna=$root/../kmpy-idna/tmp/idna-3.21/idna" \
    --external-root "truststore:io.github.kotlinmania.truststore=$root/../kmpy-truststore/tmp/truststore-0.10.5/src/truststore" \
    --external-root "typing_extensions:io.github.kotlinmania.typingextensions=$root/../kmpy-typing-extensions/tmp/typing_extensions-4.16.0/src" \
    --output-root "$scratch" \
    --provenance-prefix "$provenance_prefix" \
    "${modules[@]}"
for entry in "${selected_outputs[@]}"; do
    input=${entry%%$'\t'*}
    output=${entry#*$'\t'}
    dest="$output_root/$output"
    provenance="// $provenance_prefix$input"
    if [[ -e $dest || -L $dest ]]; then
        if [[ ! -f $dest || -L $dest ]] || [[ $(head -n 1 -- "$dest") != "$provenance" ]]; then
            echo "Refusing to replace a file without matching provenance: $dest" >&2
            exit 2
        fi
    fi
    if $check; then
        cmp "$scratch/$output" "$dest"
    else
        mkdir -p "$output_root/${output%/*}"
        mv -f -- "$scratch/$output" "$dest"
    fi
done
