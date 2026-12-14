"""Exercise the actual empty-state button callback with offline UI doubles."""
from pathlib import Path
import subprocess
import tempfile
import unittest


class FilterResetTest(unittest.TestCase):
    def test_empty_state(self):
        root = Path(__file__).resolve().parents[1]
        source = (root / "app/src/main/java/com/blasllavero/bioqra/MainActivity.java").read_text()
        start = source.index("    private void addFilterResetIfNeeded()")
        method = source[start:source.index("\n    }", start) + 6]
        empty = source.split("if(total==0) {", 1)[1].split("return;", 1)[0]
        self.assertIn("addFilterResetIfNeeded();", empty)
        harness = """
class ResetTest {
    static class ResearchCatalog { static String[] AVAILABILITY_FILTERS = {"Open", "All records"}; }
    static class Picker {
        int position;
        int getSelectedItemPosition() { return position; }
        void setSelection(int i) { position = i; }
    }
    static class Button {
        java.util.function.Consumer<Object> click;
        void setOnClickListener(java.util.function.Consumer<Object> listener) { click = listener; }
    }
    Button button(String label) { return new Button(); }
    Button action;
    void addView(Button b) { action = b; }
    ResetTest list = this, search = this;
    Picker sourcePicker = new Picker(), availabilityPicker = new Picker();
    String section = "Challenges", query = "";
    int currentPage = 3, redraws;
    int length() { return query.length(); }
    void setText(String value) { query = value; redraws++; }
    METHOD
    public static void main(String[] args) {
        for (int mask = 0; mask < 16; mask++) {
            ResetTest t = new ResetTest();
            if ((mask & 8) != 0) t.section = "Other";
            if ((mask & 4) != 0) t.query = "Clock tower";
            t.sourcePicker.position = (mask >> 1) & 1;
            t.availabilityPicker.position = 1 - (mask & 1);
            t.addFilterResetIfNeeded();
            if ((t.action != null) != (mask > 0 && mask < 8)) throw new AssertionError(mask);
            if (t.action == null) continue;
            t.action.click.accept(null);
            if (t.currentPage != 0 || !t.query.isEmpty() || t.sourcePicker.position != 0
                    || t.availabilityPicker.position != 1 || t.redraws != 1) throw new AssertionError(mask);
        }
    }
}
"""
        with tempfile.TemporaryDirectory() as folder:
            java = Path(folder) / "ResetTest.java"
            java.write_text(harness.replace("METHOD", method))
            subprocess.run(["java", str(java)], check=True)
