"""Tests for the generate-charts skill runner."""

from __future__ import annotations

import importlib.util
import tempfile
import unittest
import warnings
from pathlib import Path


REPO_ROOT = Path(__file__).resolve().parents[1]
LOCAL_FONT_PATH = REPO_ROOT / "python-lib" / "fonts" / "AlibabaPuHuiTi.ttf"


def load_chart_runner():
    runner_path = REPO_ROOT / "skills" / "generate-charts-skills" / "chart_runner.py"
    spec = importlib.util.spec_from_file_location("chart_runner", runner_path)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"Cannot load chart runner: {runner_path}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class TestGenerateChartsRunner(unittest.TestCase):
    def setUp(self) -> None:
        try:
            self.runner = load_chart_runner()
        except ModuleNotFoundError as exc:
            if exc.name == "matplotlib":
                self.skipTest("matplotlib is not installed in this test environment")
            raise
        if not LOCAL_FONT_PATH.is_file():
            self.skipTest(f"Chinese font not found: {LOCAL_FONT_PATH}")
        self.runner.FONT_PATH = str(LOCAL_FONT_PATH)

    def test_run_chart_generates_png_from_short_impl(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            impl_path = Path(tmp) / "chart_impl.py"
            output_path = Path(tmp) / "chart.png"
            impl_path.write_text(
                "\n".join(
                    [
                        "def build_chart(plt, fp, colors, apply_font):",
                        "    fig, ax = plt.subplots(figsize=(4, 3))",
                        "    ax.plot([1, 2, 3], [2, 4, 3], color=colors[0], label='趋势')",
                        "    ax.set_title('测试图表', fontproperties=fp)",
                        "    ax.set_xlabel('日期', fontproperties=fp)",
                        "    ax.set_ylabel('数值', fontproperties=fp)",
                        "    ax.legend(prop=fp)",
                        "    apply_font(fig, fp)",
                        "    return fig",
                        "",
                    ]
                ),
                encoding="utf-8",
            )

            self.runner.run_chart(impl_path, output_path, dpi=72)

            self.assertTrue(output_path.is_file())
            self.assertGreater(output_path.stat().st_size, 0)

    def test_tight_layout_does_not_warn_on_cjk_without_manual_font(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            impl_path = Path(tmp) / "chart_impl.py"
            output_path = Path(tmp) / "chart.png"
            impl_path.write_text(
                "\n".join(
                    [
                        "def build_chart(plt, fp, colors):",
                        "    fig, ax = plt.subplots(figsize=(4, 3))",
                        "    ax.plot(['1月', '2月', '3月'], [2, 4, 3], color=colors[0], label='趋势')",
                        "    ax.set_title('测试日期图表')",
                        "    ax.set_xlabel('日期')",
                        "    ax.set_ylabel('数值')",
                        "    ax.legend()",
                        "    fig.tight_layout()",
                        "    return fig",
                        "",
                    ]
                ),
                encoding="utf-8",
            )

            with warnings.catch_warnings(record=True) as caught:
                warnings.simplefilter("always")
                self.runner.run_chart(impl_path, output_path, dpi=72)
                glyph_warnings = [
                    item for item in caught if "Glyph" in str(item.message)
                ]

            self.assertTrue(output_path.is_file())
            self.assertEqual(glyph_warnings, [])


if __name__ == "__main__":
    unittest.main()
