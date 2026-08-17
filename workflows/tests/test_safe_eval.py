import unittest

from workflows.safe_eval import safe_eval_expression


class SafeEvalExpressionTest(unittest.TestCase):
    def test_supports_arithmetic_and_comparison(self):
        ctx = {"x": 2, "y": 3}
        self.assertEqual(safe_eval_expression("x + y * 2", ctx), 8)
        self.assertTrue(safe_eval_expression("x < y and y == 3", ctx))

    def test_supports_json_like_literals(self):
        ctx = {"result": {"success": True, "payload": None}}
        self.assertTrue(safe_eval_expression("result.success == true", ctx))
        self.assertTrue(safe_eval_expression("result.payload == null", ctx))

    def test_supports_dict_get(self):
        ctx = {"input": {"name": "alice"}}
        self.assertEqual(safe_eval_expression("input.get('name')", ctx), "alice")
        self.assertEqual(safe_eval_expression("input.get('missing', 'n/a')", ctx), "n/a")

    def test_blocks_unsafe_calls(self):
        with self.assertRaises(ValueError):
            safe_eval_expression("__import__('os').system('echo pwned')", {})

    def test_raises_for_unknown_names(self):
        with self.assertRaises(KeyError):
            safe_eval_expression("missing + 1", {})


if __name__ == "__main__":
    unittest.main()
