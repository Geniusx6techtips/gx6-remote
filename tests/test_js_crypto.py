"""Browser JS crypto must be byte-identical to the Python core.
Runs the crypto block extracted from controller/index.html under node
(skipped honestly if node is absent).
Credit: GeniusX6 (Adhip Pandey). MIT licence."""
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
from gx6remote.crypto import derive_session, x25519, x25519_public  # noqa: E402

ROOT = os.path.join(os.path.dirname(__file__), "..")


@unittest.skipUnless(shutil.which("node"), "node not available")
class TestJSCrypto(unittest.TestCase):
    def test_js_matches_python(self):
        html = open(os.path.join(ROOT, "controller", "index.html")).read()
        match = re.search(r"// GX6-CRYPTO-BEGIN(.*?)// GX6-CRYPTO-END",
                          html, re.S)
        self.assertIsNotNone(match, "crypto markers missing from index.html")
        script = match.group(1) + """
const C = GX6Crypto;
const hex = (b) => Buffer.from(b).toString('hex');
const unhex = (h) => new Uint8Array(Buffer.from(h, 'hex'));
const alice = unhex('77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a');
console.log(hex(C.x25519Public(alice)));
console.log(hex(C.sha256(new TextEncoder().encode('abc'))));
const hostPriv = unhex('11'.repeat(32)), ctrlPriv = unhex('22'.repeat(32));
const hostPub = C.x25519Public(hostPriv), ctrlPub = C.x25519Public(ctrlPriv);
const shared = C.x25519(ctrlPriv, hostPub);
const [send, recv] = C.deriveSession(shared, hostPub, ctrlPub, 'controller');
console.log(hex(send.seal(new TextEncoder().encode('hello gx6'),
                          new TextEncoder().encode('sess1'))));
const key = unhex('808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9f');
const ct = C.aeadEncrypt(key, unhex('070000004041424344454647'),
  new TextEncoder().encode("Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it."),
  unhex('50515253c0c1c2c3c4c5c6c7'));
console.log(hex(ct.slice(-16)));
"""
        with tempfile.NamedTemporaryFile("w", suffix=".js", delete=False) as fh:
            fh.write(script)
            path = fh.name
        try:
            out = subprocess.run(["node", path], capture_output=True,
                                 text=True, timeout=30)
        finally:
            os.unlink(path)
        self.assertEqual(out.returncode, 0, out.stderr)
        lines = out.stdout.strip().splitlines()
        self.assertEqual(lines[0],
                         "8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a")
        self.assertEqual(lines[1],
                         "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        # Session seal must equal Python's, byte for byte.
        host_pub = x25519_public(b"\x11" * 32)
        ctrl_pub = x25519_public(b"\x22" * 32)
        shared = x25519(b"\x22" * 32, host_pub)
        send, _ = derive_session(shared, host_pub, ctrl_pub, "controller")
        self.assertEqual(lines[2],
                         send.seal(b"hello gx6", b"sess1").hex())
        self.assertEqual(lines[3], "1ae10b594f09e26a7e902ecbd0600691")


if __name__ == "__main__":
    unittest.main()
