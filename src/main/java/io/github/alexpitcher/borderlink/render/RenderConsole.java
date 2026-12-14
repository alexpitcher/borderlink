package io.github.alexpitcher.borderlink.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.alexpitcher.borderlink.block.ConsoleDesk;
import io.github.alexpitcher.borderlink.client.ConsoleClient;
import io.github.alexpitcher.console.ConsoleLayout;
import io.github.alexpitcher.console.ConsoleScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Layout and click targets are built together, once per changed private snapshot. */
public final class RenderConsole implements BlockEntityRenderer<ConsoleDesk> {
    private static final int INK = 0xff0c1821, BAND = 0xff162a37, LINE = 0xff2c414e, WHITE = 0xffeef6fa,
            FAINT = 0xffa4b8c6, GREEN = 0xff65dfab, CYAN = 0xff67dcea, RED = 0xffff8072, AMBER = 0xffffbe61;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneOffset.UTC);
    private static final int LIGHT = LightTexture.FULL_BRIGHT;
    private static final RenderType PIXEL = RenderType.text(RenderGateReader.PIXEL);
    private static final ConsoleScreens<CompoundTag, Page> SCREENS = new ConsoleScreens<>();
    static {
        SCREENS.register('0', RenderConsole::register);
        SCREENS.register('1', RenderConsole::overview);
        SCREENS.register('2', RenderConsole::control);
    }

    public record Action(int x, int y, int w, int h, String op, UUID id) {
        public boolean contains(double px, double py) { return px >= x && px < x+w && py >= y && py < y+h; }
    }
    private record Rect(int x, int y, int w, int h, int color) {}
    private record Text(float x, float y, float scale, FormattedCharSequence value, int color) {}
    public record Pages(List<Page> monitors, List<Action> pads, boolean alarm, boolean muted, String title) {}
    public static final class Page {
        final List<Rect> rects = new ArrayList<>();
        final List<Text> text = new ArrayList<>();
        final List<Action> actions = new ArrayList<>();
        final String prev, next;
        public List<Action> actions() { return actions; }
        public String prev() { return prev; }
        public String next() { return next; }

        Page(String title, String extra, int color, String prev, String next) {
            this.prev = prev;
            this.next = next;
            rect(0, 0, 640, 400, INK);
            rect(0, 0, 640, 58, BAND);
            label(20, 29, 324, title, 3, WHITE);
            label(350, 29, 270, extra, 2, color);
        }
        void rect(int x, int y, int w, int h, int color) { rects.add(new Rect(x,y,w,h,color)); }
        void label(int x, int y, int w, String value, float scale, int color) {
            var font = Minecraft.getInstance().font;
            scale = Math.min(scale, (float) w / Math.max(1, font.width(DisplayPlane.signage(value))));
            scale = Math.max(scale, 1.35F);
            text.add(new Text(x, y-4*scale, scale, DisplayPlane.fit(font, value, (int)(w/scale)), color));
        }
        void button(int x, int y, int w, String label, String op, UUID id, int color) {
            rect(x,y,w,41,color);
            label(x+13,y+20,w-23,label,2.05F,op.isEmpty() ? FAINT : color == BAND ? WHITE : INK);
            if (!op.isEmpty()) actions.add(new Action(x,y,w,41,op,id));
        }
    }

    public RenderConsole(BlockEntityRendererProvider.Context ctx) {}
    private static String pretty(String value) {
        return value.isEmpty() ? "-" : value.substring(0,1).toUpperCase(Locale.ROOT)+value.substring(1).replace('_',' ').toLowerCase(Locale.ROOT);
    }
    private static String time(CompoundTag e) {
        return e.getLong("time") < 0 ? "--:--:--" : TIME.format(Instant.ofEpochMilli(e.getLong("time")));
    }
    private static Page register(CompoundTag v) {
        var p = new Page("Live register", "UTC    /    "+(1+v.getInt("page"))+" of "+Math.max(1, (v.getInt("total")+6)/7), CYAN, "prev", "next");
        String[] filters = {"All", "Approved", "Refused", "Security"};
        for (int i=0; i<4; i++) {
            int x = 20 + i*133;
            p.label(x,82,126,filters[i],2,i == v.getInt("filter") ? CYAN : FAINT);
            p.actions.add(new Action(x,60,130,44,filters[i].toLowerCase(Locale.ROOT),null));
        }
        p.label(554,82,64,"<     >",2,CYAN);
        p.actions.add(new Action(540,60,43,44,"prev",null));
        p.actions.add(new Action(584,60,55,44,"next",null));
        var rows = v.getList("rows", Tag.TAG_COMPOUND);
        if (rows.isEmpty()) p.label(22,150,580,"No matching events",2.4F,FAINT);
        for (int i=0; i<rows.size(); i++) {
            var row = rows.getCompound(i);
            int y = 106 + i*40;
            boolean incident = !row.getString("kind").isEmpty(), cleared = row.getString("outcome").equals("CLEARED");
            p.rect(0,y,640,39,incident && !row.getBoolean("ack") ? 0xff41262b : (i%2 == 0 ? BAND : INK));
            p.label(20,y+19,112,time(row),1.95F,FAINT);
            p.label(139,y+19,107,"Gate "+row.getString("gate"),2,WHITE);
            p.rect(251,y+15,9,9,incident ? RED : cleared ? GREEN : AMBER);
            String reason = row.getString("reason");
            p.label(273,y+19,217,pretty(reason.isEmpty() ? row.getString("outcome") : reason),2.15F,incident ? RED : WHITE);
            p.label(495,y+19,136,row.getString("name"),1.9F,FAINT);
            p.actions.add(new Action(0,y,640,40,"event",row.getUUID("id")));
        }
        return p;
    }
    private static String status(CompoundTag g) {
        String phase = g.getString("phase");
        return switch (phase) {
            case "UNLOADED", "STALE", "EMERGENCY", "HOLD" -> phase;
            default -> !g.getString("mode").equals("NORMAL") ? g.getString("mode") : phase.equals("IDLE") ? "OPEN" : phase;
        };
    }
    private static Page overview(CompoundTag v) {
        var p = new Page("Gate control", v.getString("title"), CYAN, "back","more");
        var gates = v.getList("lanes", Tag.TAG_COMPOUND);
        var selected = v.getCompound("gate");
        int open = 0;
        for (int i=0; i<gates.size(); i++) {
            var gate = gates.getCompound(i);
            int x = 70+i*100;
            String state = status(gate);
            boolean ok = state.equals("OPEN");
            if (ok) open++;
            int color = switch (state) {
                case "OPEN" -> GREEN;
                case "HOLD", "CLOSED", "EMERGENCY" -> RED;
                case "UNLOADED", "STALE", "OUT_OF_SERVICE" -> FAINT;
                default -> AMBER;
            };
            if (gate.equals(selected)) p.rect(x-46,132,92,185,color == RED ? 0xff41262b : BAND);
            p.label(x-26,156,78,gate.getString("label"),2.8F,color == RED ? RED : WHITE);
            for (int a : new int[]{x-29,x+29}) {
                p.rect(a-5,186,10,95,LINE);
                p.rect(a-5,198,10,22,color);
                p.rect(a-5,247,10,22,color);
            }
            if (ok) {
                p.rect(x-2,222,4,31,GREEN);
                for (int k=0;k<6;k++) p.rect(x-k*2,220+k*2,4+k*4,2,GREEN);
            } else {
                p.rect(x-24,207,48,5,color);
                p.rect(x-24,255,48,5,color);
                p.label(x-4,232,24,"!",2.5F,color);
            }
            p.label(x-37,300,83,state,1.85F,color);
            p.actions.add(new Action(x-48,130,96,190,"gate",gate.getUUID("id")));
        }
        p.label(22,92,290,open+" available",3,GREEN);
        int n = v.getInt("pending");
        p.label(400,92,224,n+" incident"+(n == 1 ? "" : "s"),3,n>0 ? RED : FAINT);
        p.rect(22,324,596,1,LINE);
        if (selected.isEmpty()) p.label(22,355,570,"No registered gates in scope",2,FAINT);
        else {
            p.label(22,358,165,"Gate "+selected.getString("label"),2.4F,WHITE);
            p.label(194,selected.contains("facility") ? 348 : 358,250,pretty(status(selected)),2.3F,CYAN);
            if (selected.contains("facility")) p.label(194,376,250,selected.getString("facility"),1.8F,FAINT);
            p.button(454,338,164,"Details  >", "gate",selected.getUUID("id"),BAND);
        }
        return p;
    }
    private static Page control(CompoundTag v) {
        var e = v.getCompound("detail");
        var g = v.getCompound("gate");
        boolean incident = !e.getString("kind").isEmpty();
        int n = v.getInt("pending");
        boolean queue = v.contains("queue");
        var p = new Page(queue ? "Incident queue" : incident ? "Incident "+e.getUUID("id").toString().substring(0,4) : "Details",
                queue ? "Back to details" : n+" unacknowledged  >", n>0 ? RED : FAINT, "newer","older");
        p.actions.add(new Action(350,0,290,60,"queue",null));
        if (queue) {
            var incidents = v.getList("queue", Tag.TAG_COMPOUND);
            if (incidents.isEmpty()) p.label(22,150,585,"No unacknowledged incidents",2.5F,FAINT);
            for (int i=0; i<incidents.size(); i++) {
                var row = incidents.getCompound(i);
                int y = 75+55*i;
                p.rect(20,y,600,51,BAND);
                p.label(32,y+24,110,time(row),2,FAINT);
                p.label(156,y+24,116,"Gate "+row.getString("gate"),2,WHITE);
                p.label(285,y+24,320,pretty(row.getString("kind")),2.1F,RED);
                p.actions.add(new Action(20,y,600,51,"event",row.getUUID("id")));
            }
            p.label(22,373,600,"Scroll to page   /   Select an incident for details",2,FAINT);
            return p;
        }
        String heading = incident ? pretty(e.getString("kind")) : e.isEmpty() ? "Monitoring" : pretty(e.getString("outcome"));
        p.label(22,94,419,heading,3.35F,incident ? RED : WHITE);
        if (!e.isEmpty()) {
            p.label(463,94,159,"Gate "+e.getString("gate"),2.6F,WHITE);
            p.label(22,139,290,pretty(e.getString("outcome"))+"   /   "+time(e),2,FAINT);
            p.label(320,139,300,e.getString("name")+"   /   "+e.getString("serial"),2,FAINT);
        }
        boolean ack = incident && !e.getBoolean("ack");
        p.button(22,174,288,ack ? "Acknowledge" : e.getBoolean("ack") ? "Acknowledged" : "No incident selected",
                ack ? "ack" : "",ack ? e.getUUID("id") : null,ack ? AMBER : BAND);
        p.button(323,174,295,v.getBoolean("muted") ? "Unmute console" : "Mute console","mute",null,BAND);
        p.rect(22,238,596,1,LINE);
        if (g.isEmpty()) return p;
        UUID id = g.getUUID("id");
        p.label(22,264,300,"Gate controls",2.35F,WHITE);
        p.label(320,264,300,g.getString("label")+"   /   "+pretty(status(g)),2,FAINT);
        String confirm = v.getString("confirm");
        if (!confirm.isEmpty()) {
            p.label(22,305,596,"Confirm "+confirm+" for gate "+g.getString("label")+"?",2,AMBER);
            p.button(22,337,287,"Cancel","cancel",id,BAND);
            p.button(323,337,295,"Confirm "+confirm,"confirm",id,CYAN);
        } else {
            boolean offline = List.of("STALE","UNLOADED").contains(status(g));
            String mode = g.getString("mode");
            p.button(22,290,287,"Close / suspend",offline || mode.equals("CLOSED") ? "" : "close",id,BAND);
            p.button(323,290,295,"Maintenance",offline || mode.equals("MAINTENANCE") ? "" : "maintenance",id,BAND);
            p.button(22,338,287,"Reopen",offline || mode.equals("NORMAL") ? "" : "reopen",id,BAND);
            p.button(323,338,295,"Safe reset",offline || mode.equals("RESET") ? "" : "reset",id,BAND);
        }
        return p;
    }

    public static Pages layout(CompoundTag v) {
        if (v.isEmpty()) {
            Page setup = new Page("Not configured", "SETUP", CYAN,"","");
            setup.label(20,190,600,"/borderlink console 012 <scope>",2.8F,WHITE);
            return new Pages(List.of(setup,setup,setup), List.of(new Action(0,0,0,0,"",null),new Action(0,0,0,0,"",null)),false,false,"");
        }
        boolean alarm = v.hasUUID("alert");
        return new Pages(SCREENS.render(v.getString("preset"),v),
                List.of(new Action(0,0,0,0,"mute",null), new Action(0,0,0,0,alarm ? "ack" : "", alarm ? v.getUUID("alert") : null)),
                alarm, v.getBoolean("muted"), v.getString("authority"));
    }

    public boolean shouldRenderOffScreen(ConsoleDesk desk) { return true; }
    public void render(ConsoleDesk desk, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Pages pages = ConsoleClient.pages(desk);
        if (pages == null) return;
        pose.pushPose();
        pose.translate(.5,0,.5);
        pose.mulPose(Axis.YP.rotationDegrees(-desk.layout().yaw()));
        pose.scale(1/16F,1/16F,1/16F);
        pose.translate(-24,0,-8);
        for (int i=0; i<5; i++) {
            var surface = ConsoleLayout.SURFACES.get(i);
            var o = surface.origin();
            pose.pushPose();
            pose.translate(o.x,o.y,o.z);
            if (i < 3) {
                pose.mulPose(Axis.YP.rotation((float)Math.atan2(-surface.right().z, surface.right().x)));
                pose.scale(.023F,-.023F,1);
                draw(pages.monitors().get(i), pose.last().pose(), buffers);
            } else {
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                pose.scale(.024F,-.024F,1);
                boolean lit = i == 3 ? pages.muted() : pages.alarm();
                int color = i == 3 ? CYAN : AMBER;
                var m = pose.last().pose();
                var vc = buffers.getBuffer(PIXEL);
                DisplayPlane.rect(vc,m,0,0,100,100,0,color,LIGHT);
                if (!lit) DisplayPlane.rect(vc,m,4,4,96,96,.005F,INK,LIGHT);
                text(m, buffers, new Text(12,37,3,DisplayPlane.seq(i == 3 ? "MUTE" : "ACK"),lit ? INK : color));
            }
            pose.popPose();
        }
        var vc = buffers.getBuffer(PIXEL);
        DisplayPlane.rect(vc,pose.last().pose(),29.3F,13.17F,29.78F,13.4F,4.51F,pages.alarm() ? RED : GREEN,LIGHT);
        if (!pages.title().isBlank()) {
            pose.translate(31.64,14.12,3.82);
            pose.mulPose(Axis.YP.rotationDegrees(-22.5F));
            pose.translate(.02,0,.59);
            pose.scale(.023F,-.023F,1);
            DisplayPlane.rect(vc,pose.last().pose(),0,0,650,72,0,BAND,LIGHT);
            var label = DisplayPlane.fit(Minecraft.getInstance().font, pages.title().toUpperCase(Locale.ROOT)+"   /   "+
                    desk.getBlockPos().getX()+" : "+desk.getBlockPos().getZ(),148);
            text(pose.last().pose(),buffers,new Text(46,17,3.6F,label,FAINT));
        }
        pose.popPose();
    }
    private static void draw(Page page, Matrix4f m, MultiBufferSource buffers) {
        var vc = buffers.getBuffer(PIXEL);
        float z = 0;
        for (Rect r : page.rects) {
            DisplayPlane.rect(vc,m,r.x,r.y,r.x+r.w,r.y+r.h,z,r.color,LIGHT);
            z += .0004F;
        }
        for (Text line : page.text) text(m,buffers,line);
    }
    private static void text(Matrix4f m, MultiBufferSource buffers, Text line) {
        Matrix4f matrix = new Matrix4f(m).translate(line.x,line.y,.06F).scale(line.scale,line.scale,1);
        Minecraft.getInstance().font.drawInBatch(line.value,0,0,line.color,false,matrix,buffers,Font.DisplayMode.NORMAL,0,LIGHT);
    }
}
