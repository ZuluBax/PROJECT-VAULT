"""Generates import test files for Aegis, 2FAS and Google Authenticator, independently of the Kotlin code.
Formats from: Aegis docs/vault.md + decrypt.py, 2FAS Android BackupKeyGeneratorPbkdf/CipherAes/DataEncrypted,
Google migration payload (google_auth.proto as published in the Aegis repo). All secrets are FAKE test values.
Run: python3 scripts/make_import_fixtures.py <output dir>   (needs the 'cryptography' package)"""
import base64, json, os, sys, urllib.parse
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.scrypt import Scrypt
from cryptography.hazmat.primitives.kdf.pbkdf2 import PBKDF2HMAC
from cryptography.hazmat.primitives import hashes

out = sys.argv[1]
S = "JBSWY3DPEHPK3PXP"          # public example key (10 bytes)
S2 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"  # "12345678901234567890" (RFC test key)
PASSWORD = "import test password"

def write(name, data):
    with open(os.path.join(out, name), "wb" if isinstance(data, bytes) else "w") as f: f.write(data)

# ---------- Aegis ----------
def aegis_entry(t, issuer, name, secret, algo="SHA1", digits=6, period=30):
    info = {"secret": secret, "algo": algo, "digits": digits}
    if t in ("totp", "steam"): info["period"] = period
    if t == "hotp": info["counter"] = 0
    return {"type": t, "uuid": "00000000-0000-4000-8000-%012d" % abs(hash(issuer+name) % 10**12), "name": name, "issuer": issuer,
            "note": "", "favorite": False, "icon": None, "info": info, "groups": []}
entries = [
    aegis_entry("totp", "Example Bank", "alice@example.com", S),
    aegis_entry("totp", "Café 銀行", "bob", S2, "SHA256", 8, 60),
    aegis_entry("totp", "Third Co", "carol", S, "SHA512", 6, 30),
    aegis_entry("hotp", "Counter Co", "dave", S),             # skipped: HOTP
    aegis_entry("steam", "Steam", "erin", S, "SHA1", 5, 30),   # skipped: Steam
    aegis_entry("totp", "Seven Digits", "frank", S, "SHA1", 7, 30),  # skipped: 7 digits
]
db = {"version": 3, "entries": entries, "groups": []}
write("aegis_plain.json", json.dumps({"version": 1, "header": {"slots": None, "params": None}, "db": db}, ensure_ascii=False, indent=2))

def aegis_encrypted(n):
    master = os.urandom(32); salt = os.urandom(32)
    kek = Scrypt(salt=salt, length=32, n=n, r=8, p=1).derive(PASSWORD.encode())
    kn = os.urandom(12); wrapped = AESGCM(kek).encrypt(kn, master, None)
    cn = os.urandom(12); content = AESGCM(master).encrypt(cn, json.dumps(db, ensure_ascii=False).encode(), None)
    slot = {"type": 1, "uuid": "11111111-1111-4111-8111-111111111111", "key": wrapped[:-16].hex(),
            "key_params": {"nonce": kn.hex(), "tag": wrapped[-16:].hex()}, "n": n, "r": 8, "p": 1, "salt": salt.hex(), "repaired": True}
    return json.dumps({"version": 1, "header": {"slots": [slot], "params": {"nonce": cn.hex(), "tag": content[-16:].hex()}},
                       "db": base64.b64encode(content[:-16]).decode()}, indent=2)
write("aegis_encrypted.json", aegis_encrypted(2**15))      # Aegis's real settings
write("aegis_encrypted_fast.json", aegis_encrypted(2**10))  # cheap, for repeated tests

# ---------- 2FAS ----------
def service(name, secret, issuer, account, algo="SHA1", digits=6, period=30, token="TOTP"):
    return {"name": name, "secret": secret, "updatedAt": 1700000000000, "serviceTypeID": None,
            "otp": {"link": None, "label": f"{issuer}:{account}", "account": account, "issuer": issuer, "digits": digits,
                    "period": period, "algorithm": algo, "counter": 0, "tokenType": token, "source": "Link"},
            "order": {"position": 0}, "badge": None, "icon": None, "groupId": None}
services = [
    service("Example Bank", S, "Example Bank", "alice@example.com"),
    service("Café 銀行", S2, "Café 銀行", "bob", "SHA256", 8, 60),
    service("Counter Co", S, "Counter Co", "dave", token="HOTP"),   # skipped
    service("Steam", S, "Steam", "erin", token="STEAM", digits=5),  # skipped
]
base = {"groups": [], "updatedAt": 1700000000000, "schemaVersion": 4, "appVersionCode": 1, "appVersionName": "test", "appOrigin": "android"}
write("twofas_plain.2fas", json.dumps(dict(base, services=services), ensure_ascii=False, indent=2))
salt = os.urandom(256 // 8)
key = PBKDF2HMAC(algorithm=hashes.SHA256(), length=32, salt=salt, iterations=10000).derive(PASSWORD.encode())
def enc(plain: bytes) -> str:
    iv = os.urandom(12); data = AESGCM(key).encrypt(iv, plain, None)
    return ":".join(base64.b64encode(x).decode() for x in (data, salt, iv))
write("twofas_encrypted.2fas", json.dumps(dict(base, services=[], servicesEncrypted=enc(json.dumps(services, ensure_ascii=False).encode()),
                                               reference=enc(b"reference")), indent=2))

# ---------- Google Authenticator export (protobuf, hand-encoded) ----------
def varint(v):
    b = bytearray()
    while True:
        x = v & 0x7f; v >>= 7
        b.append(x | (0x80 if v else 0))
        if not v: return bytes(b)
def field(no, wire, payload): return varint(no << 3 | wire) + payload
def ld(no, data): return field(no, 2, varint(len(data)) + data)
def vi(no, v): return field(no, 0, varint(v))
def otp(secret_b32, name, issuer, algo=1, digits=1, typ=2):
    secret = base64.b32decode(secret_b32 + "=" * (-len(secret_b32) % 8))
    return ld(1, secret) + ld(2, name.encode()) + ld(3, issuer.encode()) + vi(4, algo) + vi(5, digits) + vi(6, typ) + vi(7, 0)
def payload(otps, size=1, index=0, batch_id=42):
    return b"".join(ld(1, o) for o in otps) + vi(2, 1) + vi(3, size) + vi(4, index) + vi(5, batch_id)
def uri(p): return "otpauth-migration://offline?data=" + urllib.parse.quote(base64.b64encode(p).decode(), safe="")
single = payload([
    otp(S, "Example Bank:alice@example.com", "Example Bank"),
    otp(S2, "bob", "Café 銀行", algo=2, digits=2),
    otp(S, "dave", "Counter Co", typ=1),   # skipped: HOTP
    otp(S, "mallory", "Old Co", algo=4),   # skipped: MD5
])
write("google_single.txt", uri(single))
write("google_batch_1_of_2.txt", uri(payload([otp(S, "one", "Batch Co")], size=2, index=0, batch_id=7)))
write("google_batch_2_of_2.txt", uri(payload([otp(S2, "two", "Batch Co", algo=3)], size=2, index=1, batch_id=7)))
print("fixtures written to", out)
