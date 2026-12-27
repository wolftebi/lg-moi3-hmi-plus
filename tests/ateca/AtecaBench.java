package moi3.performance;

import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.drawable.shape.PolyLineDrawable;
import de.vw.mib.graphics.math.geometry.Point2f;
import de.vw.mib.widgets.models.WidgetModel;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import moi3.features.TimeModule;

/** Desktop-only test double for graphics, service lookup and the page's polling clock. */
public final class AtecaBench {
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static final class ASLTimeAndDateServiceTarget {
        int[] sample;
        boolean broken;
        int[] getCurrentDateAndTimeAsIntArray() {
            if (broken) throw new IllegalStateException("test: clock offline");
            return sample;
        }
    }

    static final class ServiceReference {}
    static final class BundleContext {
        int reads, releases;
        boolean missing;
        ASLTimeAndDateServiceTarget value;
        ServiceReference getServiceReference(String name) {
            reads++;
            return missing ? null : new ServiceReference();
        }
        Object getService(ServiceReference ref) { return value; }
        void ungetService(ServiceReference ref) { releases++; }
    }

    static class ClockService {
        static final BundleContext bus = new BundleContext();
        static class ASLFrameworkFactory {
            static ASLFrameworkFactory getASLFrameworkAPI() { return new ASLFrameworkFactory(); }
            ASLFrameworkFactory getServices() { return this; }
            BundleContext getBundleContext() { return bus; }
        }
    }

    static class Host {
        // Only the isolated updateClock method sees this deterministic time source.
        static class System { static long ms; static long nanoTime() { return ms * 1_000_000L; } }
        static class ShiftLightTheme {
            static int accent = 0xffc98460;
            static int accentColor() { return accent; }
        }
        static class Image { int repaints; void repaint() { repaints++; } }
        final Image clockFace = new Image();
        final AnalogClockUI clockUI = new AnalogClockUI();
        long lastClockPoll = -1;
        int lastClockSecond = -1;
    }

    static void registration() {
        TimeModule.tick();
        NativeTileSpec time = PerformanceExtension.selected;
        check("Time".equals(time.label) && time.count()==1, "expected one clock page");
        check(time.kind(0)==PerformancePage.ANALOG_CLOCK, "wrong clock page");
        check(NativeTileSpec.forApp(time.app)==time, "app identity");
        check(time.normalize(-1)==0 && time.normalize(1)==0, "selection fallback");
        check(time.hasVisiblePages() && time.visiblePages(0).length==1, "clock not visible");
        TileThemeSettings.hidden = 1L << time.kind(0);
        check(!time.hasVisiblePages() && time.visiblePages(TileThemeSettings.hidden).length==0, "hidden");
        TileThemeSettings.hidden = 0;
        TimeModule.tick();
        check(PerformanceExtension.selected==time && time.hasVisiblePages(), "re-enable");
        System.out.println("PASS Time: registration, single page, hide and reselect");
    }

    static void readings() {
        BundleContext bus = ClockService.bus;
        bus.missing = true;
        check(NavTileGuidance.carClockSecond()==-1 && bus.releases==0, "absent reference");
        bus.missing = false;
        check(NavTileGuidance.carClockSecond()==-1 && bus.releases==1, "missing service");
        ASLTimeAndDateServiceTarget clock = bus.value = new ASLTimeAndDateServiceTarget();
        clock.broken = true;
        check(NavTileGuidance.carClockSecond()==-1, "provider exception");
        clock.broken = false;
        int[][] invalid = {null, {}, {2026,1,1,1,2}, {1999,1,1,12,0,0},
            {2026,1,1,-1,0,0}, {2026,1,1,24,0,0}, {2026,1,1,0,-1,0},
            {2026,1,1,0,60,0}, {2026,1,1,0,0,-1}, {2026,1,1,0,0,60}};
        for (int[] sample : invalid) {
            clock.sample = sample;
            check(NavTileGuidance.carClockSecond()==-1, "invalid sample: "+Arrays.toString(sample));
        }
        check(bus.reads==bus.releases+1, "service release count");
        System.out.println("PASS Clock: 13 unavailable or invalid inputs");
        for (int s=0; s<86400; s++) {
            LocalTime t = LocalTime.ofSecondOfDay(s);
            clock.sample = new int[]{2026,1,1,t.getHour(),t.getMinute(),t.getSecond()};
            check(NavTileGuidance.carClockSecond()==s, "clock conversion");
            near(AnalogClockHands.hourDegrees(s), (t.getHour()%12 + t.getMinute()/60. + t.getSecond()/3600.) * 30.);
            near(AnalogClockHands.minuteDegrees(s), (t.getMinute() + t.getSecond()/60.) * 6.);
            near(AnalogClockHands.secondDegrees(s), t.getSecond()*6.);
        }
        check(bus.reads==bus.releases+1, "unbalanced service references");
        System.out.println("PASS Clock: 86400 local times, 259200 hand angles");
    }

    static void near(double x, double expected) {
        if (!(Math.abs(x-expected)<0.0001)) throw new AssertionError(x+" != "+expected);
    }

    static final class Size implements WidgetModel {
        int pixels;
        public int get_width(){return pixels;}
        public int get_height(){return pixels;}
    }

    static void paint(AnalogClockUI clock, int size, int second) {
        Size widget = new Size();
        widget.pixels=size;
        List<Point2f[]> strokes = PolyLineDrawable.lines;
        strokes.clear();
        clock.paint(new Graphics3D(),null,widget,null,null,false,1f,0);
        check(strokes.size()==(second<0?13:16), "expected rim, 12 ticks and 0 or 3 hands");
        check(strokes.get(0).length>12, "missing rim");
        for (Point2f[] line : strokes) for (Point2f p : line)
            check(p.x>=0 && p.x<=size && p.y>=0 && p.y<=size, "clipped stroke");
        if (second<0) return;
        // Check the final pixels' direction, not just the intermediate degree values.
        int[] periods={43200,3600,60};
        for (int h=0; h<3; h++) {
            Point2f end = strokes.get(13+h)[1];
            double dx=end.x-size/2., dy=size/2.-end.y;
            double radians=2*Math.PI*second/periods[h];
            check(Math.hypot(dx,dy)>size/6., "collapsed hand");
            near(Math.IEEEremainder(Math.atan2(dx,dy)-radians,2*Math.PI),0);
        }
    }

    static void lifecycle() {
        ASLTimeAndDateServiceTarget clock = ClockService.bus.value;
        ClockItem tile = new ClockItem();
        int reads = ClockService.bus.reads;
        Host.System.ms=0;
        clock.sample = new int[]{2026,12,31,23,59,59};
        tile.pulse();
        paint(tile.clockUI,244,86399);
        clock.sample = new int[]{2027,1,1,0,0,0};
        Host.System.ms=999;
        tile.pulse();
        check(ClockService.bus.reads==reads+1 && tile.clockFace.repaints==1, "early poll");
        Host.System.ms=1000;
        tile.pulse();
        check(ClockService.bus.reads==reads+2 && tile.clockFace.repaints==2, "midnight redraw");
        paint(tile.clockUI,244,0);
        Host.System.ms=2000;
        tile.pulse();
        check(tile.clockFace.repaints==2, "unnecessary redraw");
        ClockService.bus.missing=true;
        Host.System.ms=3000;
        tile.pulse();
        paint(tile.clockUI,244,-1);
        tile.clockUI.deInit();
        // No pulses while the test host is away. Recreate the page on return.
        ClockService.bus.missing=false;
        clock.sample = new int[]{2027,1,1,10,8,36};
        Host.System.ms=9000;
        tile=new ClockItem();
        tile.pulse();
        paint(tile.clockUI,244,36516);
        Host.ShiftLightTheme.accent++;
        tile.pulse();
        check(tile.clockFace.repaints==2, "accent redraw");
        tile.clockUI.deInit();
        System.out.println("PASS Clock: 999/1000 ms, midnight, loss, reopen and accent");
    }

    static void sizes() {
        AnalogClockUI ui = new AnalogClockUI();
        int frames=0;
        for (int[] viewport : new int[][]{{302,330},{344,420},{538,544}}) {
            int w=viewport[0],h=viewport[1];
            int top=DialLayout.topBelowTitle(16,44,32), size=DialLayout.size(w,h,top);
            check(size>0 && size<=400 && DialLayout.y(h,top,size)+size<=h,"vertical bounds");
            for (int slot=0; slot<9; slot++) {
                int left=DialLayout.x(w,size)+DialLayout.shift(slot)-60;
                check(left>=0 && left+size<=w,"slot bounds");
                for (int second : new int[]{-1,0,1,10800,22530,36516,43200,64799,86399}) {
                    ui.update(second,0xffc98460);
                    paint(ui,size,second);
                    frames++;
                }
            }
        }
        ui.deInit();
        System.out.println("PASS Clock: "+frames+" recorded frames, 3 sizes x 9 slots x 9 samples");
    }

    static void rpm() {
        Map<String,String> feed = new HashMap<>();
        feed.put("schema","1");feed.put("origin","HMI");
        feed.put("rpm.count","1");feed.put("rpm.valid","true");feed.put("rpm.supported","true");
        feed.put("rpm.state","VALID");feed.put("rpm.unit","rpm");feed.put("rpm.raw","2400");
        for (int v : new int[]{0,800,2400,VehicleReadings.RPM_MAX}) {
            feed.put("rpm.raw",String.valueOf(v));
            VehicleReadings.Dial d=VehicleReadings.dial(feed,VehicleReadings.ENGINE_SPEED);
            check(d.valid && d.value==v && !d.outOfAxis, "RPM "+v);
        }
        feed.put("rpm.raw",String.valueOf(VehicleReadings.RPM_MAX+1));
        VehicleReadings.Dial over=VehicleReadings.dial(feed,VehicleReadings.ENGINE_SPEED);
        check(over.valid && over.outOfAxis && over.fraction==1000, "overscale");
        feed.put("rpm.raw","2400");
        String[][] invalid={{"rpm.raw",null},{"rpm.raw","NaN"},{"rpm.raw","Infinity"},{"rpm.raw","-5"},
            {"rpm.raw","not a number"},{"rpm.state","LAST KNOWN"},{"rpm.valid","false"},
            {"rpm.supported","false"},{"rpm.count","0"},{"rpm.unit","km/h"},{"origin","TEST"},{"schema","2"}};
        for (String[] bad : invalid) {
            Map<String,String> test=new HashMap<>(feed);
            if (bad[1]==null) test.remove(bad[0]); else test.put(bad[0],bad[1]);
            VehicleReadings.Dial d=VehicleReadings.dial(test,VehicleReadings.ENGINE_SPEED);
            check(!d.valid && "--".equals(d.text), "invalid RPM "+Arrays.toString(bad));
        }
        System.out.println("PASS RPM: 5 numeric and 12 unavailable readings");
    }

    public static void main(String[] args) {
        registration();
        readings();
        lifecycle();
        sizes();
        rpm();
    }
}

class TileThemeSettings {
    static long hidden;
    static long hiddenPages() { return hidden; }
    static DialFace dialFace() { return DialFace.BLANK; }
}
class TileText { static String text(String key) { return key; } }
class DialStyles { static ThemeStyle style(String key) { return null; } }
class ThemeStyle {
    double num(String group,String section,String key,double fallback) { return fallback; }
    int color(String group,String section,String key,int fallback) { return fallback; }
}
class VectorDial {
    static class FillArc { FillArc(float[] points,int color) {} }
}
class VectorInstrumentsUI {
    static class FillArcMesh {
        float angle;
        int argb;
        final FillArcMesh mesh=this;
        FillArcMesh(Object manager) {}
        void upload(VectorDial.FillArc arc,float radius) { angle=radius; }
        void draw(Graphics3D g,float x,float y,float a) {}
        void dispose() {}
    }
}
