#!/usr/bin/env python3
"""Signing for the iPhone TestFlight build, through the App Store Connect API.

Runs on GitHub's macOS server (.github/workflows/ios.yml). It never prints a secret.

  prepare   Make sure an Apple Distribution certificate exists for this repo (creates one the first time and keeps
            its private key, encrypted with the IOS_SIGNING_PASSWORD secret, in ios/signing/distribution.p12.enc),
            registers the app's bundle ID if needed, makes a fresh App Store provisioning profile, and writes:
              $RUNNER_TEMP/signing/distribution.p12      the certificate and key (password: IOS_SIGNING_PASSWORD)
              $RUNNER_TEMP/signing/profile.mobileprovision
              $GITHUB_OUTPUT  identity=<SHA-1>  profile=<UUID>  new_cert=<true|false>
  register  Register the app's bundle ID with Apple if it is not registered yet.
  check-app Fail with a clear message if the app has no App Store Connect record yet.

Environment: ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8 (the .p8 file's text), IOS_SIGNING_PASSWORD, APP_ID (bundle ID).
"""
import base64
import json
import os
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request

import jwt  # PyJWT

API = "https://api.appstoreconnect.apple.com/v1"
HERE = os.path.dirname(os.path.abspath(__file__))
ENC_P12 = os.path.join(HERE, "distribution.p12.enc")
PROFILE_NAME = "HMD TestFlight"


def env(name):
    value = os.environ.get(name, "")
    if not value.strip():
        sys.exit(f"::error::The GitHub secret {name} is missing. See docs/IPHONE.md.")
    return value


def token():
    key = env("ASC_KEY_P8").replace("\\n", "\n")
    now = int(time.time())
    return jwt.encode({"iss": env("ASC_ISSUER_ID"), "iat": now, "exp": now + 1000, "aud": "appstoreconnect-v1"},
                      key, algorithm="ES256", headers={"kid": env("ASC_KEY_ID"), "typ": "JWT"})


def call(method, path, body=None, params=None):
    url = API + path + ("?" + urllib.parse.urlencode(params) if params else "")
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method,
                                 headers={"Authorization": "Bearer " + token(), "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req) as resp:
            raw = resp.read()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        detail = e.read().decode(errors="replace")
        sys.exit(f"::error::App Store Connect API {method} {path} failed ({e.code}): {detail}")


OPENSSL = os.environ.get("OPENSSL", "openssl")  # OpenSSL 3 (Homebrew), not macOS's LibreSSL


def openssl(*args, data=None):
    return subprocess.run([OPENSSL, *args], input=data, capture_output=True, check=True).stdout


def password_env():
    # openssl reads the password from the environment, so it never appears in a command line.
    os.environ["HMD_PW"] = env("IOS_SIGNING_PASSWORD")
    return "env:HMD_PW"


def p12_cert_der(p12):
    pem = openssl("pkcs12", "-in", p12, "-nokeys", "-clcerts", "-passin", password_env(), "-legacy")
    return openssl("x509", "-outform", "DER", data=pem)


def fingerprint(der):
    out = openssl("x509", "-inform", "DER", "-noout", "-fingerprint", "-sha1", data=der).decode()
    return out.strip().split("=", 1)[1].replace(":", "").upper()


def serial(der):
    out = openssl("x509", "-inform", "DER", "-noout", "-serial", data=der).decode()
    return out.strip().split("=", 1)[1].upper().lstrip("0")


def find_certificate(der):
    """The App Store Connect certificate matching this one, if it is still valid."""
    want = serial(der)
    certs = call("GET", "/certificates", params={"filter[certificateType]": "DISTRIBUTION", "limit": "200"})["data"]
    for c in certs:
        if c["attributes"].get("serialNumber", "").upper().lstrip("0") == want:
            return c["id"]
    return None


def create_certificate(workdir, p12):
    key = os.path.join(workdir, "key.pem")
    csr = os.path.join(workdir, "csr.pem")
    openssl("genrsa", "-out", key, "2048")
    openssl("req", "-new", "-key", key, "-out", csr, "-subj", "/CN=HMD GitHub Actions/C=US")
    created = call("POST", "/certificates", {"data": {"type": "certificates", "attributes": {
        "certificateType": "DISTRIBUTION", "csrContent": open(csr).read()}}})["data"]
    der = base64.b64decode(created["attributes"]["certificateContent"])
    cer = os.path.join(workdir, "cert.pem")
    open(cer, "wb").write(openssl("x509", "-inform", "DER", "-outform", "PEM", data=der))
    # -legacy keeps the p12 readable by macOS's keychain (OpenSSL 3 defaults to AES, which `security` rejects).
    openssl("pkcs12", "-export", "-legacy", "-inkey", key, "-in", cer, "-out", p12, "-passout", password_env())
    # Keep the key for later runs, encrypted (AES-256, PBKDF2) with the IOS_SIGNING_PASSWORD secret.
    openssl("enc", "-aes-256-cbc", "-pbkdf2", "-iter", "600000", "-salt", "-in", p12, "-out", ENC_P12,
            "-pass", password_env())
    return created["id"], der


def bundle_id(identifier):
    found = call("GET", "/bundleIds", params={"filter[identifier]": identifier, "limit": "200"})["data"]
    for b in found:
        if b["attributes"]["identifier"] == identifier:
            return b["id"]
    print(f"Registering the bundle ID {identifier}")
    return call("POST", "/bundleIds", {"data": {"type": "bundleIds", "attributes": {
        "identifier": identifier, "name": "Heavy MACH Defense remake", "platform": "IOS"}}})["data"]["id"]


def fresh_profile(bundle, cert):
    old = call("GET", "/profiles", params={"filter[name]": PROFILE_NAME, "limit": "200"})["data"]
    for p in old:
        call("DELETE", "/profiles/" + p["id"])
    created = call("POST", "/profiles", {"data": {"type": "profiles",
        "attributes": {"name": PROFILE_NAME, "profileType": "IOS_APP_STORE"},
        "relationships": {"bundleId": {"data": {"type": "bundleIds", "id": bundle}},
                          "certificates": {"data": [{"type": "certificates", "id": cert}]}}}})["data"]
    return created["attributes"]["uuid"], base64.b64decode(created["attributes"]["profileContent"])


def prepare():
    out = os.path.join(os.environ.get("RUNNER_TEMP", tempfile.gettempdir()), "signing")
    os.makedirs(out, exist_ok=True)
    p12 = os.path.join(out, "distribution.p12")
    cert_id, der, new_cert = None, None, False
    if os.path.exists(ENC_P12):
        try:
            openssl("enc", "-d", "-aes-256-cbc", "-pbkdf2", "-iter", "600000", "-in", ENC_P12, "-out", p12,
                    "-pass", password_env())
        except subprocess.CalledProcessError:
            sys.exit("::error::Could not decrypt ios/signing/distribution.p12.enc: the IOS_SIGNING_PASSWORD secret "
                     "is not the one used when it was made. Put the old password back, or delete that file to make "
                     "a new certificate.")
        der = p12_cert_der(p12)
        cert_id = find_certificate(der)
        if cert_id is None:
            print("The saved certificate was revoked or has expired: making a new one.")
    if cert_id is None:
        with tempfile.TemporaryDirectory() as work:
            cert_id, der = create_certificate(work, p12)
        new_cert = True
    uuid, content = fresh_profile(bundle_id(env("APP_ID")), cert_id)
    open(os.path.join(out, "profile.mobileprovision"), "wb").write(content)
    with open(os.environ["GITHUB_OUTPUT"], "a") as gh:
        gh.write(f"identity={fingerprint(der)}\nprofile={uuid}\nnew_cert={'true' if new_cert else 'false'}\n")
    print(f"Signing ready: profile {uuid}")


def register():
    bundle_id(env("APP_ID"))


def check_app():
    identifier = env("APP_ID")
    apps = call("GET", "/apps", params={"filter[bundleId]": identifier})["data"]
    if not any(a["attributes"]["bundleId"] == identifier for a in apps):
        sys.exit(f"::error::App Store Connect has no app with the bundle ID {identifier} yet. Create it once "
                 f"(App Store Connect > Apps > + > New App, pick that bundle ID), then run this workflow again. "
                 f"See docs/IPHONE.md.")
    print("App Store Connect app found.")


if __name__ == "__main__":
    {"register": register, "prepare": prepare, "check-app": check_app}[sys.argv[1]]()
