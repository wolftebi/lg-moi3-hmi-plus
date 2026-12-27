#!/usr/bin/env python3
"""Compile the clock and RPM tests off-car in a disposable, isolated classpath."""
import re
import shutil
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
SRC = ROOT / "Tools/hmi-local/overlay/performance/src/moi3/performance"
TIME = ROOT / "Tools/hmi-oncar/features/src/moi3/features/TimeModule.java"
PACKAGE = "moi3.performance"
GFX = "de.vw.mib.graphics"
WIDGETS = "de.vw.mib.widgets"

# These are compile-time stand-ins, not a simulator of the supplier's graphics stack.
# Record the high-alpha stroke of each line; the first, translucent pass is a halo.
STUBS = {
    GFX + ".Color4f": "class Color4f { public Color4f(int argb) {} }",
    GFX + ".Rectangle": "class Rectangle {}",
    GFX + ".GraphicsException": "class GraphicsException extends RuntimeException {}",
    GFX + ".drawable.DrawableException": """class DrawableException extends RuntimeException {
        public DrawableException(Throwable t) { super(t); }
    }""",
    GFX + ".math.geometry.Point2f": """class Point2f {
        public final float x,y;
        public Point2f(float x,float y) { this.x=x;this.y=y; }
    }""",
    GFX + ".Graphics3D": """class Graphics3D {
        public Graphics3D getDrawableManager() { return this; }
        public Object getMeshManager() { return this; }
        public de.vw.mib.graphics.drawable.shape.PolyLineDrawable createPolyLineDrawable() {
            return new de.vw.mib.graphics.drawable.shape.PolyLineDrawable();
        }
    }""",
    GFX + ".drawable.shape.PolyLineDrawable": """class PolyLineDrawable {
        public static final java.util.List<Point2f[]> lines = new java.util.ArrayList<>();
        private Point2f[] points;
        private float alpha;
        public void setName(String s) {}
        public void setClosed(boolean b) {}
        public void setCoordinates2D(Point2f[] p) { points=p; }
        public void setColor(Color4f c) {}
        public void setStrokeWidth(float w) {}
        public void setAlpha(float a) { alpha=a; }
        public void draw() { if (alpha==1f) lines.add(points.clone()); }
    }""",
    WIDGETS + ".models.ViewModel": "interface ViewModel {}",
    WIDGETS + ".models.WidgetModel": "interface WidgetModel { int get_width(); int get_height(); }",
    WIDGETS + ".ui.AbstractWidgetUI": """abstract class AbstractWidgetUI {
        public abstract void paint(Graphics3D g,ViewModel v,WidgetModel w,Rectangle clip,
                                   Rectangle bounds,boolean debug,float alpha,int effect);
        public void deInit() {}
        protected void disposeDrawable(Object o) {}
        protected void logDrawableError(Throwable t) { throw new AssertionError(t); }
    }""",
}


def method(source, signature):
    """Keep the original method body; fail visibly if the expected shape changes."""
    pattern = r"(?ms)^([ ]*)" + re.escape(signature) + r"\s*\{.*?^\1\}"
    matches = list(re.finditer(pattern, source))
    if len(matches) != 1:
        raise ValueError(f"Expected exactly one {signature}, got {len(matches)}")
    return matches[0].group()


def prepare(tmp):
    sources = [TIME, HERE / "AtecaBench.java"]
    for name in ("AnalogClockHands", "AnalogClockUI", "DialFace", "DialLayout",
                 "NativeTileSpec", "VehicleReadings", "DisplayUnits"):
        sources.append(SRC / (name + ".java"))

    for name, body in STUBS.items():
        package, _, cls = name.rpartition(".")
        file = tmp / (cls + ".java")
        header = f"package {package};\n"
        if cls in ("AbstractWidgetUI", "PolyLineDrawable"):
            header += f"import {GFX}.*;\nimport {GFX}.math.geometry.Point2f;\nimport {WIDGETS}.models.*;\n"
        file.write_text(header + "public " + body + "\n", encoding="utf-8")
        sources.append(file)

    nav = (SRC / "NavTileGuidance.java").read_text(encoding="utf-8")
    page = (SRC / "PerformancePage.java").read_text(encoding="utf-8")
    glue = tmp / "PerformanceExtension.java"
    constants = [line for line in page.splitlines() if "static final int " in line
                 and any(k in line for k in ("ANALOG_CLOCK", "TEMPERATURE_SUMMARY",
                                             "AUDIO_VU", "PICTURE_FRAME"))]
    glue.write_text(
        f"package {PACKAGE};\nimport {PACKAGE}.AtecaBench.*;\n"
        "public final class PerformanceExtension {\n"
        "    static NativeTileSpec selected;\n"
        "    public static void enableTile(String label) { selected=NativeTileSpec.forLabel(label); }\n"
        "}\nclass LaunchTimer {\n" +
        next(line for line in (SRC / "LaunchTimer.java").read_text(encoding="utf-8").splitlines()
             if "static final int PAGE_0_100" in line) +
        "\n}\nclass PerformancePage {\n" + "\n".join(constants) + "\n}\n" +
        "class NavTileGuidance extends AtecaBench.ClockService {\n" +
        method(nav, "static int carClockSecond()") + "\n}\n" +
        "class ClockItem extends AtecaBench.Host {\n" +
        method(page, "private void updateClock()") + "\n    void pulse() { updateClock(); }\n}\n",
        encoding="utf-8")
    return sources + [glue]


def main():
    java = shutil.which("java")
    if java is None:
        raise SystemExit("Install a JDK (11 or newer) before running this test.")
    with TemporaryDirectory(prefix="ateca-clock-") as directory:
        tmp = Path(directory)
        sources = prepare(tmp)
        # Standard JDK compiler entry point, also works without a javac launcher.
        subprocess.run([java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-proc:none",
                        "-encoding", "UTF-8", "-classpath", str(tmp), "-d", str(tmp),
                        *map(str, sources)], check=True)
        subprocess.run([java, "-Xmx128m", "-cp", str(tmp), PACKAGE + ".AtecaBench"], check=True)


if __name__ == "__main__":
    main()
