"""Crypto test vectors: RFC 7748, RFC 5869, RFC 8439 + session behaviour.
Credit: GeniusX6 (Adhip Pandey). MIT licence."""
import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from gx6remote.crypto import (  # noqa: E402
    aead_decrypt, aead_encrypt, chacha20_block, derive_session,
    generate_keypair, hkdf_sha256, poly1305_mac, x25519, x25519_public,
)


class TestX25519(unittest.TestCase):
    def test_rfc7748_vectors(self):
        self.assertEqual(
            x25519(bytes.fromhex(
                "a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4"),
                bytes.fromhex(
                "e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c")
            ).hex(),
            "c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552")
        self.assertEqual(
            x25519(bytes.fromhex(
                "4b66e9d4d1b4673c5ad22691957d6af5c11b6421e0ea01d42ca4db8e6fdc2a1a"),
                bytes.fromhex(
                "e5210f12786811d3f4b7959d0538ae2c31dbe7106fc03c3efc4cd549c715a493")
            ).hex(),
            "7a7f5f60b5ede60a964ffc8c7386e8b4bbc7fc8e045f6530203070983deb8364")

    def test_rfc7748_alice_bob(self):
        alice = bytes.fromhex(
            "77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        bob_pub = bytes.fromhex(
            "de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f")
        self.assertEqual(x25519_public(alice).hex(),
                         "8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a")
        self.assertEqual(x25519(alice, bob_pub).hex(),
                         "4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742")

    def test_agreement_and_small_order_rejection(self):
        a_priv, a_pub = generate_keypair()
        b_priv, b_pub = generate_keypair()
        self.assertEqual(x25519(a_priv, b_pub), x25519(b_priv, a_pub))
        with self.assertRaises(ValueError):
            x25519(a_priv, b"\x00" * 32)


class TestHKDF(unittest.TestCase):
    def test_rfc5869_case1(self):
        okm = hkdf_sha256(b"\x0b" * 22,
                          bytes.fromhex("000102030405060708090a0b0c"),
                          bytes.fromhex("f0f1f2f3f4f5f6f7f8f9"), 42)
        self.assertEqual(okm.hex(),
                         "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865")


class TestChaChaPoly(unittest.TestCase):
    def test_rfc8439_block(self):
        key = bytes(range(32))
        nonce = bytes.fromhex("000000090000004a00000000")
        self.assertEqual(chacha20_block(key, 1, nonce).hex(),
                         "10f1e7e4d13b5915500fdd1fa32071c4c7d1f4c733c068030422aa9ac3d46c4e"
                         "d2826446079faa0914c2d705d98b02a2b5129cd1de164eb9cbd083e8a2503c4e")

    def test_rfc8439_poly1305(self):
        msg = b"Cryptographic Forum Research Group"
        key = bytes.fromhex("85d6be7857556d337f4452fe42d506a80103808afb0db2fd4abff6af4149f51b")
        self.assertEqual(poly1305_mac(msg, key).hex(),
                         "a8061dc1305136c6c22b8baf0c0127a9")

    def test_rfc8439_aead(self):
        key = bytes.fromhex("808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9f")
        nonce = bytes.fromhex("070000004041424344454647")
        aad = bytes.fromhex("50515253c0c1c2c3c4c5c6c7")
        pt = (b"Ladies and Gentlemen of the class of '99: If I could offer you "
              b"only one tip for the future, sunscreen would be it.")
        ct = aead_encrypt(key, nonce, pt, aad)
        self.assertTrue(ct.hex().startswith("d31a8d34648e60db7b86afbc53ef7ec2"))
        self.assertEqual(ct[-16:].hex(), "1ae10b594f09e26a7e902ecbd0600691")
        self.assertEqual(aead_decrypt(key, nonce, ct, aad), pt)

    def test_tamper_rejected(self):
        key, nonce = os.urandom(32), os.urandom(12)
        ct = bytearray(aead_encrypt(key, nonce, b"secret frame", b"aad"))
        ct[0] ^= 1
        with self.assertRaises(ValueError):
            aead_decrypt(key, nonce, bytes(ct), b"aad")
        with self.assertRaises(ValueError):
            aead_decrypt(key, nonce, aead_encrypt(key, nonce, b"x", b"aad"), b"other")


class TestSession(unittest.TestCase):
    def _pair(self):
        h_priv, h_pub = generate_keypair()
        c_priv, c_pub = generate_keypair()
        shared_h = x25519(h_priv, c_pub)
        shared_c = x25519(c_priv, h_pub)
        host = derive_session(shared_h, h_pub, c_pub, "host")
        ctrl = derive_session(shared_c, h_pub, c_pub, "controller")
        return host, ctrl

    def test_bidirectional(self):
        (h_send, h_recv), (c_send, c_recv) = self._pair()
        self.assertEqual(c_recv.open(h_send.seal(b"frame", b"s1"), b"s1"), b"frame")
        self.assertEqual(h_recv.open(c_send.seal(b"click", b"s1"), b"s1"), b"click")

    def test_replay_rejected(self):
        (h_send, _), (_, c_recv) = self._pair()
        blob = h_send.seal(b"frame", b"s1")
        c_recv.open(blob, b"s1")
        with self.assertRaises(ValueError):
            c_recv.open(blob, b"s1")

    def test_wrong_session_aad_rejected(self):
        (h_send, _), (_, c_recv) = self._pair()
        with self.assertRaises(ValueError):
            c_recv.open(h_send.seal(b"frame", b"s1"), b"s2")


if __name__ == "__main__":
    unittest.main()
