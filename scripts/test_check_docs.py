import unittest

from check_docs import VALE_OFF


class ValeOffTest(unittest.TestCase):
    def test_every_directive_that_turns_rules_off_matches(self) -> None:
        for comment in ("<!-- vale off -->", "<!-- vale CQ = NO -->", "<!-- vale CQ.Puffery = NO -->",
                        "<!--vale CQ=NO-->", "<!-- Vale OFF -->", "<!-- vale Vale.Spelling = no -->",
                        "<!-- vale my-style.Rule = NO -->", '<!-- vale CQ.Puffery["seamless", "robust"] = NO -->',
                        '<!-- vale CQ.Puffery["a=b"] = NO -->', '<!-- vale CQ.Puffery["a>b"] = NO -->'):
            with self.subTest(comment=comment):
                self.assertIsNotNone(VALE_OFF.search(f"Text.\n\n{comment}\n\nMore text.\n"))

    def test_directives_that_turn_rules_on_and_prose_do_not_match(self) -> None:
        for text in ("<!-- vale on -->", "<!-- vale CQ = YES -->", "<!-- vale CQ.Puffery = YES -->",
                     "Rejects `vale off` outside this file.", "<!-- valeoff -->"):
            with self.subTest(text=text):
                self.assertIsNone(VALE_OFF.search(text))


if __name__ == "__main__":
    unittest.main()
