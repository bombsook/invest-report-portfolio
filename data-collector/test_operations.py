import unittest
from unittest.mock import patch
from datetime import date
from urllib.error import HTTPError, URLError
from collector import collect_one

class Recovery(unittest.TestCase):
    def setUp(self):
        self.first=date(2026,12,1)
        self.days={date(2026,11,30):100,date(2026,12,29):101}
        self.waits=[]

    def run_one(self):
        return collect_one("GLD",min(self.days),max(self.days),self.first,self.waits.append,set(self.days))

    @patch("collector.fetch")
    def test_retry_recovery(self, fetch):
        fetch.side_effect=[URLError("offline"),{},self.days]
        self.assertEqual(self.run_one(),(self.days,"OK",3))
        self.assertEqual(self.waits,[10,30])

    @patch("collector.fetch")
    def test_no_stale_fallback(self, fetch):
        fetch.return_value={min(self.days):100,self.first:98}
        self.assertEqual(self.run_one(),({},"INCOMPLETE",4))
        self.assertEqual(self.waits,[10,30,60])

    @patch("collector.fetch")
    def test_invalid_symbol(self, fetch):
        fetch.side_effect=HTTPError("",404,"",{},None)
        self.assertEqual(self.run_one(),({},"HTTP_404",1))
        self.assertFalse(self.waits)
