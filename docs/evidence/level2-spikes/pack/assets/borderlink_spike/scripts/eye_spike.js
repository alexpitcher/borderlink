// SPIKE 1b/2/4: eye-candy script: GlobalRegister, a 600x240 GraphicsTexture drawn with java.awt, one textured quad, the arrivals cache.
var REGC = Packages.com.lx862.mtrscripting.mod.impl.mtr.util.ante.ANTEGlobalRegisterJS;
function report(k, v) { try { REGC.put("spike.eye." + k, String(v)); } catch (e) { } }
report("loaded", "top-level ran");
function create(ctx, state, entity) {
    var t0 = Date.now();
    try {
        state.W = 600; state.H = 240;
        state.gt = new GraphicsTexture(state.W, state.H);
        report("gt", "created " + state.W + "x" + state.H);
    } catch (e) { report("create_err", e); }
    
    state.last = 0; state.uploads = 0; state.uploadMs = 0; state.createMs = Date.now() - t0;
    report("createMs", state.createMs);
}
function draw(state, text) {
    var g = state.gt.graphics;
    g.setColor(new java.awt.Color(0x13263C)); g.fillRect(0, 0, state.W, state.H);
    g.setColor(java.awt.Color.WHITE);
    try { if (!state.font) { state.font = Resources.readFont(Resources.id("borderlink_spike:fonts/barlow-semibold.ttf")).deriveFont(java.awt.Font.PLAIN, 22); } g.setFont(state.font); state.fontSrc = "pack ttf"; }
    catch (e) { g.setFont(new java.awt.Font("SansSerif", 0, 22)); state.fontSrc = "SansSerif (" + e + ")"; }
    g.drawString(text, 12, 40);
    g.drawString("16 services 12:34 Delayed Exp 12:40  Cancelled", 12, 80);
}
function render(ctx, state, entity) {
    var now = Date.now();
    if (state.gt && now - state.last >= 1000) {
        state.last = now;
        try { report("config.station", entity.getCustomConfig("station", "?")); report("config.platforms", entity.getCustomConfig("platforms", "?")); } catch (e) { report("config_err", e); }
        var reg = "?";
        try { reg = String(REGC.get("borderlink.cancelled")); } catch (e) { report("reg_err", e); }
        var t0 = Date.now();
        try {
            draw(state, "register: " + reg);
            state.gt.upload();
        } catch (e) { report("draw_err", e); }
        state.uploads++; state.uploadMs += Date.now() - t0;
        report("uploads", state.uploads); report("avgUploadMs", (state.uploadMs / state.uploads).toFixed(2)); report("font", state.fontSrc); report("sawRegister", reg);
        try {   // the client arrivals cache, from a script
            var ids = new Packages.org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet();
            var p = String(REGC.get("spike.platform")); if (p !== "null") ids.add(java.lang.Long.valueOf(p));
            var list = Packages.org.mtr.mod.data.ArrivalsCacheClient.INSTANCE.requestArrivals(ids);
            report("arrivalsCache", list.size() + " rows for platform " + p);
        } catch (e) { report("arrivals_err", e); }
    }
    if (state.gt && !state.model) {
        try {
        var mb = new RawMeshBuilder(4, "light", state.gt.identifier);
        var w = 10, h = 4;                                   // blocks
        mb.vertex(0, 0, 0).normal(0, 0, 1).uv(0, 1).endVertex();
        mb.vertex(w, 0, 0).normal(0, 0, 1).uv(1, 1).endVertex();
        mb.vertex(w, h, 0).normal(0, 0, 1).uv(1, 0).endVertex();
        mb.vertex(0, h, 0).normal(0, 0, 1).uv(0, 0).endVertex();
        var rm = new RawModel(); rm.append(mb.getMesh());
        state.holder = new DynamicModelHolder(); state.holder.uploadLater(rm); state.model = state.holder;
        report("model", "queued via DynamicModelHolder");
        } catch (e) { report("model_err", e); state.model = null; state.modelFailed = true; }
    }
    if (state.model) {
        var m = new Matrices(); m.translate(0.5, 0, 0.5);
        ctx.drawModel(state.holder, m);
    }
}
function dispose(ctx, state, entity) { try { if (state.gt) state.gt.close(); } catch (e) { } }
