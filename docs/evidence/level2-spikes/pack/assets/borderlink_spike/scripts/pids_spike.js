// SPIKE 1a: can a JCM PIDS script reach ANTEGlobalRegisterJS (Java -> script and script -> Java)?
var REG = null, ERR = "";
function create(ctx, state, pids) {
    try { REG = Packages.com.lx862.mtrscripting.mod.impl.mtr.util.ante.ANTEGlobalRegisterJS; } catch (e) { ERR = "load: " + e; }
}
function render(ctx, state, pids) {
    var seen = "n/a";
    try {
        if (REG === null) REG = Packages.com.lx862.mtrscripting.mod.impl.mtr.util.ante.ANTEGlobalRegisterJS;
        seen = String(REG.get("borderlink.cancelled"));
        REG.put("spike.pids.saw", seen);
        REG.put("spike.pids.frames", String((parseInt(String(REG.get("spike.pids.frames") || "0"), 10) || 0) + 1));
    } catch (e) { ERR = "use: " + e; try { Packages.com.lx862.mtrscripting.mod.impl.mtr.util.ante.ANTEGlobalRegisterJS.put("spike.pids.err", String(e)); } catch (e2) { } }
    Rect.create("d").size(pids.width, pids.height).pos(0, 0).color(0x203040).draw(ctx);
    Text.create("d").text("saw=" + seen + (ERR ? " ERR " + ERR : "")).size(pids.width, Math.max(2, pids.height / 3)).pos(0, 0).color(0xFFFFFF).fontMC().draw(ctx);
}
function dispose(ctx, state, pids) {}
