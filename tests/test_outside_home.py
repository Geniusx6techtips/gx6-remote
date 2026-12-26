"""Outside-home: wss URL parsing, TLS flag, deep link (no code leak)."""
import unittest
from gx6remote import protocol as proto
from gx6remote import ws as wsmod

class TestOutsideHome(unittest.TestCase):
    def test_wss_defaults_443(self):
        self.assertEqual(wsmod.parse_ws_url("wss://remote.example.com"),
                         ("remote.example.com", 443, "/"))
        self.assertTrue(wsmod.is_secure_url("wss://remote.example.com"))
    def test_ws_lan(self):
        self.assertEqual(wsmod.parse_ws_url("ws://192.168.1.10:8876"),
                         ("192.168.1.10", 8876, "/"))
        self.assertFalse(wsmod.is_secure_url("ws://192.168.1.10:8876"))
    def test_wss_explicit_port_path(self):
        self.assertEqual(wsmod.parse_ws_url("wss://relay.example.com:8443/ws"),
                         ("relay.example.com", 8443, "/ws"))
    def test_bad_scheme(self):
        with self.assertRaises(ValueError):
            wsmod.parse_ws_url("https://example.com")
    def test_deep_link_no_code(self):
        link = proto.connect_deep_link("GX6-ABCD-1234", "wss://remote.example.com")
        self.assertTrue(link.startswith("gx6remote://connect?device=GX6-ABCD-1234"))
        self.assertIn("relay=wss%3A%2F%2Fremote.example.com", link)
        self.assertNotIn("code", link)

if __name__ == "__main__":
    unittest.main()
