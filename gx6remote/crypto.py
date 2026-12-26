"""GX6 Remote cryptographic core. Pure Python, standard library only.

Credit: GeniusX6 (Adhip Pandey). MIT licence.

Implements, from the public specifications:
  * X25519 key agreement            -- RFC 7748
  * HKDF-SHA256 key derivation      -- RFC 5869
  * ChaCha20-Poly1305 AEAD          -- RFC 8439

No third-party crypto is used anywhere in the core.  The ChaCha20 keystream
is XORed with the plaintext as one big integer, which keeps pure-Python
throughput usable for JPEG frames.
"""
from __future__ import annotations

import hashlib
import hmac
import os
import struct
import threading

__all__ = [
    "x25519", "x25519_public", "generate_keypair",
    "hkdf_sha256", "chacha20_block", "chacha20_xor", "poly1305_mac",
    "aead_encrypt", "aead_decrypt", "SessionCipher", "derive_session",
    "fingerprint",
]

# ---------------------------------------------------------------- X25519 ---
_P = 2 ** 255 - 19
_A24 = 121665  # (486662 - 2) / 4


def _clamp(k: bytes) -> int:
    b = bytearray(k)
    if len(b) != 32:
        raise ValueError("X25519 private key must be 32 bytes")
    b[0] &= 248
    b[31] &= 127
    b[31] |= 64
    return int.from_bytes(b, "little")


def x25519(private_key: bytes, peer_public: bytes) -> bytes:
    """RFC 7748 X25519. Raises ValueError on an all-zero (small-order) result."""
    if len(peer_public) != 32:
        raise ValueError("X25519 public key must be 32 bytes")
    k = _clamp(private_key)
    # Mask the top bit of the received u-coordinate, per RFC 7748 section 5.
    u = int.from_bytes(peer_public, "little") & ((1 << 255) - 1)
    x1, x2, z2, x3, z3, swap = u, 1, 0, u, 1, 0
    for t in range(254, -1, -1):
        kt = (k >> t) & 1
        swap ^= kt
        if swap:
            x2, x3 = x3, x2
            z2, z3 = z3, z2
        swap = kt
        a = (x2 + z2) % _P
        aa = a * a % _P
        b = (x2 - z2) % _P
        bb = b * b % _P
        e = (aa - bb) % _P
        c = (x3 + z3) % _P
        d = (x3 - z3) % _P
        da = d * a % _P
        cb = c * b % _P
        x3 = (da + cb) ** 2 % _P
        z3 = x1 * (da - cb) ** 2 % _P
        x2 = aa * bb % _P
        z2 = e * (aa + _A24 * e) % _P
    if swap:
        x2, x3 = x3, x2
        z2, z3 = z3, z2
    result = x2 * pow(z2, _P - 2, _P) % _P
    out = result.to_bytes(32, "little")
    if out == b"\x00" * 32:
        raise ValueError("X25519 produced all-zero shared secret (bad peer key)")
    return out


def x25519_public(private_key: bytes) -> bytes:
    return x25519(private_key, (9).to_bytes(32, "little"))


def generate_keypair() -> tuple[bytes, bytes]:
    """Return (private_key, public_key), each 32 bytes."""
    priv = os.urandom(32)
    return priv, x25519_public(priv)


def fingerprint(public_key: bytes) -> str:
    """Short human-checkable fingerprint of a public key."""
    return hashlib.sha256(public_key).hexdigest()[:16]


# ------------------------------------------------------------------ HKDF ---
def hkdf_sha256(ikm: bytes, salt: bytes | None, info: bytes, length: int) -> bytes:
    """RFC 5869 HKDF with SHA-256."""
    if length > 255 * 32:
        raise ValueError("HKDF output too long")
    if salt is None:
        salt = b"\x00" * 32
    prk = hmac.new(salt, ikm, hashlib.sha256).digest()
    okm, t, counter = b"", b"", 1
    while len(okm) < length:
        t = hmac.new(prk, t + info + bytes([counter]), hashlib.sha256).digest()
        okm += t
        counter += 1
    return okm[:length]


# -------------------------------------------------------------- ChaCha20 ---
def _rotl(v: int, n: int) -> int:
    return ((v << n) | (v >> (32 - n))) & 0xFFFFFFFF


def _quarter(x: list[int], a: int, b: int, c: int, d: int) -> None:
    x[a] = (x[a] + x[b]) & 0xFFFFFFFF; x[d] = _rotl(x[d] ^ x[a], 16)
    x[c] = (x[c] + x[d]) & 0xFFFFFFFF; x[b] = _rotl(x[b] ^ x[c], 12)
    x[a] = (x[a] + x[b]) & 0xFFFFFFFF; x[d] = _rotl(x[d] ^ x[a], 8)
    x[c] = (x[c] + x[d]) & 0xFFFFFFFF; x[b] = _rotl(x[b] ^ x[c], 7)


def chacha20_block(key: bytes, counter: int, nonce: bytes) -> bytes:
    """One 64-byte ChaCha20 block (RFC 8439 section 2.3)."""
    if len(key) != 32 or len(nonce) != 12:
        raise ValueError("ChaCha20 needs a 32-byte key and 12-byte nonce")
    consts = struct.unpack("<4I", b"expand 32-byte k")
    state = list(consts) + list(struct.unpack("<8I", key)) + \
        [counter & 0xFFFFFFFF] + list(struct.unpack("<3I", nonce))
    x = state[:]
    for _ in range(10):
        _quarter(x, 0, 4, 8, 12); _quarter(x, 1, 5, 9, 13)
        _quarter(x, 2, 6, 10, 14); _quarter(x, 3, 7, 11, 15)
        _quarter(x, 0, 5, 10, 15); _quarter(x, 1, 6, 11, 12)
        _quarter(x, 2, 7, 8, 13); _quarter(x, 3, 4, 9, 14)
    return struct.pack("<16I", *[((x[i] + state[i]) & 0xFFFFFFFF) for i in range(16)])


def chacha20_xor(key: bytes, counter: int, nonce: bytes, data: bytes) -> bytes:
    """ChaCha20 encryption/decryption (same operation).

    The keystream is built block by block, then XORed with the data as a
    single big integer -- much faster in pure Python than a byte loop.
    """
    if not data:
        return b""
    blocks = []
    for i in range((len(data) + 63) // 64):
        blocks.append(chacha20_block(key, counter + i, nonce))
    stream = b"".join(blocks)[:len(data)]
    return (int.from_bytes(data, "little") ^
            int.from_bytes(stream, "little")).to_bytes(len(data), "little")


# -------------------------------------------------------------- Poly1305 ---
def poly1305_mac(msg: bytes, key: bytes) -> bytes:
    """Poly1305 one-time authenticator (RFC 8439 section 2.5)."""
    if len(key) != 32:
        raise ValueError("Poly1305 key must be 32 bytes")
    r = int.from_bytes(key[:16], "little") & 0x0FFFFFFC0FFFFFFC0FFFFFFC0FFFFFFF
    s = int.from_bytes(key[16:], "little")
    p = (1 << 130) - 5
    acc = 0
    for i in range(0, len(msg), 16):
        chunk = msg[i:i + 16]
        n = int.from_bytes(chunk, "little") + (1 << (8 * len(chunk)))
        acc = ((acc + n) * r) % p
    return ((acc + s) & ((1 << 128) - 1)).to_bytes(16, "little")


# ------------------------------------------------------------------ AEAD ---
def _pad16(data: bytes) -> bytes:
    return b"\x00" * ((16 - len(data) % 16) % 16)


def aead_encrypt(key: bytes, nonce: bytes, plaintext: bytes,
                 aad: bytes = b"") -> bytes:
    """ChaCha20-Poly1305 AEAD (RFC 8439 section 2.8). Returns ct || tag."""
    poly_key = chacha20_block(key, 0, nonce)[:32]
    ciphertext = chacha20_xor(key, 1, nonce, plaintext)
    mac_data = (aad + _pad16(aad) + ciphertext + _pad16(ciphertext) +
                struct.pack("<Q", len(aad)) + struct.pack("<Q", len(ciphertext)))
    return ciphertext + poly1305_mac(mac_data, poly_key)


def aead_decrypt(key: bytes, nonce: bytes, ct_and_tag: bytes,
                 aad: bytes = b"") -> bytes:
    """Verify and decrypt. Raises ValueError on any tampering."""
    if len(ct_and_tag) < 16:
        raise ValueError("ciphertext too short")
    ciphertext, tag = ct_and_tag[:-16], ct_and_tag[-16:]
    poly_key = chacha20_block(key, 0, nonce)[:32]
    mac_data = (aad + _pad16(aad) + ciphertext + _pad16(ciphertext) +
                struct.pack("<Q", len(aad)) + struct.pack("<Q", len(ciphertext)))
    expected = poly1305_mac(mac_data, poly_key)
    if not hmac.compare_digest(expected, tag):
        raise ValueError("AEAD authentication failed")
    return chacha20_xor(key, 1, nonce, ciphertext)


# --------------------------------------------------------------- sessions ---
class SessionCipher:
    """One direction of an E2E session.

    Nonce = 4-byte per-direction prefix || 8-byte big-endian counter.
    The counter travels in front of each ciphertext; the receiver requires
    strictly increasing counters, which makes replayed frames useless.
    (The relay transport is ordered, so strict increase is safe.)
    """

    def __init__(self, key: bytes, nonce_prefix: bytes):
        if len(key) != 32 or len(nonce_prefix) != 4:
            raise ValueError("session key must be 32 bytes, prefix 4 bytes")
        self._key = key
        self._prefix = nonce_prefix
        self._send_counter = 0
        self._recv_last = -1
        self._lock = threading.Lock()  # frame thread + replies share a cipher

    def seal(self, plaintext: bytes, aad: bytes = b"") -> bytes:
        with self._lock:
            counter = self._send_counter
            self._send_counter += 1
            nonce = self._prefix + counter.to_bytes(8, "big")
            return counter.to_bytes(8, "big") + aead_encrypt(
                self._key, nonce, plaintext, aad)

    def open(self, blob: bytes, aad: bytes = b"") -> bytes:
        with self._lock:
            if len(blob) < 8 + 16:
                raise ValueError("sealed message too short")
            counter = int.from_bytes(blob[:8], "big")
            if counter <= self._recv_last:
                raise ValueError(f"replayed/out-of-order counter {counter}")
            nonce = self._prefix + blob[:8]
            plaintext = aead_decrypt(self._key, nonce, blob[8:], aad)
            self._recv_last = counter  # only advance after successful verify
            return plaintext


def derive_session(shared_secret: bytes, host_pub: bytes, controller_pub: bytes,
                   role: str) -> tuple[SessionCipher, SessionCipher]:
    """Derive (send_cipher, recv_cipher) for role 'host' or 'controller'.

    Both sides must pass host/controller public keys in the same order; the
    salt binds the keys to this exact pair of identities.
    """
    if role not in ("host", "controller"):
        raise ValueError("role must be 'host' or 'controller'")
    salt = hashlib.sha256(b"GX6-Remote-v1" + host_pub + controller_pub).digest()
    okm = hkdf_sha256(shared_secret, salt, b"gx6-remote-v1 session keys", 72)
    c2h = SessionCipher(okm[0:32], okm[32:36])    # controller -> host
    h2c = SessionCipher(okm[36:68], okm[68:72])   # host -> controller
    return (h2c, c2h) if role == "host" else (c2h, h2c)
