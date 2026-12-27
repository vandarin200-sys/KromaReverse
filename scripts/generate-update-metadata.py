#!/usr/bin/env python3
"""Generate signed update metadata (update.json) for KromaReverse GitHub Releases.

The script:
1. Computes the SHA-256 and byte size of the release APK.
2. Builds the canonical signing payload (shared with Kotlin `UpdateSigningPayload`).
3. Signs it with the release keystore (or a PEM private key) using OpenSSL.
4. Verifies its own signature before writing update.json.

Never commit private keys. In CI the keystore comes from GitHub Secrets.
"""

import argparse
import base64
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
from datetime import datetime, timezone

HEADER = "UPDATE_METADATA_V1"
VERSION_RE = re.compile(r"^\d+\.\d+(\.\d+)?([-.][0-9A-Za-z]+([.-][0-9A-Za-z]+)*)?$")
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
MAX_NOTES_LENGTH = 20000


def fail(message: str) -> "None":
    print(f"error: {message}", file=sys.stderr)
    raise SystemExit(1)


def sha256_file(path: str) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        while True:
            chunk = handle.read(1024 * 1024)
            if not chunk:
                break
            digest.update(chunk)
    return digest.hexdigest()


def build_signing_payload(
    version: str,
    version_code: int,
    release_type: str,
    mandatory: bool,
    package_name: str,
    download_url: str,
    sha256_hex: str,
    apk_size: int,
    published_at: str,
    release_notes: str,
) -> bytes:
    lines = [
        HEADER,
        f"version={version}",
        f"versionCode={version_code}",
        f"releaseType={release_type}",
        f"mandatory={'true' if mandatory else 'false'}",
        f"packageName={package_name}",
        f"downloadUrl={download_url}",
        f"sha256={sha256_hex}",
        f"apkSize={apk_size}",
        f"publishedAt={published_at}",
        "releaseNotes:",
    ]
    return ("\n".join(lines) + "\n" + release_notes).encode("utf-8")


def run_tool(command, **kwargs):
    try:
        return subprocess.run(command, check=True, capture_output=True, **kwargs)
    except FileNotFoundError:
        fail(f"perintah tidak ditemukan: {command[0]}")
    except subprocess.CalledProcessError as error:
        stderr = error.stderr.decode("utf-8", "replace") if isinstance(error.stderr, bytes) else (error.stderr or "")
        fail(f"{command[0]} gagal: {stderr.strip() or error}")


def extract_private_key_from_keystore(keystore: str, store_password: str, alias: str, key_password: str, workdir: str) -> str:
    p12_path = os.path.join(workdir, "update-signing.p12")
    key_path = os.path.join(workdir, "update-signing.pem")
    probe_path = os.path.join(workdir, "probe.pem")
    temp_store_pass = "kroma-update-tmp"
    base_cmd = [
        "keytool", "-importkeystore",
        "-srckeystore", keystore,
        "-destkeystore", p12_path,
        "-deststoretype", "PKCS12",
        "-srcstorepass", store_password,
        "-deststorepass", temp_store_pass,
        "-srcalias", alias,
        "-destalias", alias,
        "-noprompt",
    ]
    attempts = []
    if key_password:
        attempts.append(base_cmd + ["-srckeypass", key_password])
    attempts.append(base_cmd)
    last_error = None
    for command in attempts:
        result = subprocess.run(command, capture_output=True)
        if result.returncode == 0:
            last_error = None
            break
        last_error = result.stderr.decode("utf-8", "replace").strip()
    if last_error:
        fail(f"gagal membaca keystore: {last_error}")

    # Verify the password by exporting the key without a passphrase; the temp p12 is discarded afterwards.
    probe = subprocess.run(
        ["openssl", "pkcs12", "-in", p12_path, "-nocerts", "-nodes", "-passin", f"pass:{temp_store_pass}"],
        capture_output=True,
    )
    if probe.returncode != 0:
        fail(f"gagal mengekstrak kunci privat dari keystore: {probe.stderr.decode('utf-8', 'replace').strip()}")
    with open(key_path, "wb") as handle:
        handle.write(probe.stdout)
    os.chmod(key_path, 0o600)
    for leftover in (p12_path, probe_path):
        try:
            os.remove(leftover)
        except OSError:
            pass
    return key_path


def sign_payload(payload: bytes, key_pem: str, workdir: str) -> bytes:
    payload_path = os.path.join(workdir, "payload.bin")
    signature_path = os.path.join(workdir, "signature.der")
    with open(payload_path, "wb") as handle:
        handle.write(payload)
    run_tool(["openssl", "dgst", "-sha256", "-sign", key_pem, "-out", signature_path, payload_path])
    with open(signature_path, "rb") as handle:
        return handle.read()


def verify_signature(payload: bytes, signature: bytes, key_pem: str, workdir: str) -> None:
    public_path = os.path.join(workdir, "public.pem")
    payload_path = os.path.join(workdir, "verify-payload.bin")
    signature_path = os.path.join(workdir, "verify-signature.der")
    run_tool(["openssl", "pkey", "-in", key_pem, "-pubout", "-out", public_path])
    with open(payload_path, "wb") as handle:
        handle.write(payload)
    with open(signature_path, "wb") as handle:
        handle.write(signature)
    result = subprocess.run(
        ["openssl", "dgst", "-sha256", "-verify", public_path, "-signature", signature_path, payload_path],
        capture_output=True,
    )
    if result.returncode != 0:
        fail("verifikasi tanda tangan metadata gagal")


def main() -> int:
    parser = argparse.ArgumentParser(description="Generate signed update.json for KromaReverse releases.")
    parser.add_argument("--apk", required=True, help="Path to the signed release APK")
    parser.add_argument("--version", required=True, help="Version name without leading 'v', e.g. 2.0.0")
    parser.add_argument("--version-code", required=True, type=int, help="Monotonic version code, e.g. 20000")
    parser.add_argument("--release-type", choices=["stable", "beta"], default="stable")
    parser.add_argument("--mandatory", default="false", help="true or false")
    parser.add_argument("--notes-file", help="File with release notes (markdown)")
    parser.add_argument("--notes", default="", help="Release notes text when --notes-file is not used")
    parser.add_argument("--package-name", default="com.aistudio.kromareverse.vkqmtr")
    parser.add_argument("--repo", required=True, help="GitHub repository as OWNER/REPO")
    parser.add_argument("--tag", help="Release tag (default: v<version>)")
    parser.add_argument("--asset-name", default="app-release.apk")
    parser.add_argument("--published-at", help="Release date YYYY-MM-DD (default: today UTC)")
    parser.add_argument("--output", required=True, help="Output path for update.json")
    parser.add_argument("--keystore", help="Release keystore (.jks/.p12) used to sign the APK")
    parser.add_argument("--store-password", help="Keystore password")
    parser.add_argument("--key-alias", default="upload")
    parser.add_argument("--key-password", help="Key password (defaults to store password)")
    parser.add_argument("--signing-key", help="PEM private key path (alternative to --keystore)")
    args = parser.parse_args()

    version = args.version.strip()
    if not VERSION_RE.match(version):
        fail(f"versi tidak valid: {version}")
    if args.version_code <= 0:
        fail("version-code harus lebih besar dari 0")
    if not args.apk or not os.path.isfile(args.apk):
        fail(f"APK tidak ditemukan: {args.apk}")
    if "/" not in args.repo or args.repo.startswith("/") or args.repo.endswith("/"):
        fail(f"repo tidak valid: {args.repo}")
    if not args.package_name or " " in args.package_name:
        fail("package-name tidak valid")

    published_at = args.published_at or datetime.now(timezone.utc).strftime("%Y-%m-%d")
    if not DATE_RE.match(published_at):
        fail(f"published-at harus YYYY-MM-DD: {published_at}")

    if args.notes_file:
        if not os.path.isfile(args.notes_file):
            fail(f"catatan rilis tidak ditemukan: {args.notes_file}")
        with open(args.notes_file, "r", encoding="utf-8") as handle:
            release_notes = handle.read().strip()
    else:
        release_notes = (args.notes or "").strip()
    if len(release_notes) > MAX_NOTES_LENGTH:
        fail(f"catatan rilis melebihi {MAX_NOTES_LENGTH} karakter")

    mandatory_text = str(args.mandatory).strip().lower()
    if mandatory_text not in ("true", "false", "1", "0", "yes", "no"):
        fail("mandatory harus true atau false")
    mandatory = mandatory_text in ("true", "1", "yes")

    tag = (args.tag or f"v{version}").strip()
    download_url = f"https://github.com/{args.repo}/releases/download/{tag}/{args.asset_name}"
    apk_size = os.path.getsize(args.apk)
    sha256_hex = sha256_file(args.apk)
    if not SHA256_RE.match(sha256_hex):
        fail("gagal menghitung SHA-256 APK")

    payload = build_signing_payload(
        version=version,
        version_code=args.version_code,
        release_type=args.release_type,
        mandatory=mandatory,
        package_name=args.package_name,
        download_url=download_url,
        sha256_hex=sha256_hex,
        apk_size=apk_size,
        published_at=published_at,
        release_notes=release_notes,
    )

    if not args.keystore and not args.signing_key:
        fail("kunci penanda tangan wajib: gunakan --keystore atau --signing-key")
    if args.keystore and not args.store_password:
        fail("--store-password wajib saat memakai --keystore")

    with tempfile.TemporaryDirectory(prefix="kroma-update-sign-") as workdir:
        os.chmod(workdir, 0o700)
        if args.keystore:
            key_path = extract_private_key_from_keystore(
                args.keystore,
                args.store_password,
                args.key_alias,
                args.key_password or args.store_password,
                workdir,
            )
        else:
            if not os.path.isfile(args.signing_key):
                fail(f"signing key tidak ditemukan: {args.signing_key}")
            key_path = args.signing_key
        signature = sign_payload(payload, key_path, workdir)
        verify_signature(payload, signature, key_path, workdir)

    document = {
        "version": version,
        "versionCode": args.version_code,
        "releaseType": args.release_type,
        "mandatory": mandatory,
        "packageName": args.package_name,
        "downloadUrl": download_url,
        "sha256": sha256_hex,
        "apkSize": apk_size,
        "releaseNotes": release_notes,
        "publishedAt": published_at,
        "signature": base64.b64encode(signature).decode("ascii"),
    }

    output_dir = os.path.dirname(os.path.abspath(args.output))
    os.makedirs(output_dir, exist_ok=True)
    with open(args.output, "w", encoding="utf-8") as handle:
        json.dump(document, handle, indent=2, ensure_ascii=False)
        handle.write("\n")

    print(f"update.json ditulis: {args.output}")
    print(f"version={version} versionCode={args.version_code} releaseType={args.release_type} mandatory={mandatory}")
    print(f"sha256={sha256_hex} apkSize={apk_size}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
