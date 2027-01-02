package salve.avatar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.GestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

/** Shared room/overlay host for the approved illustrated character and its local motion rig. */
class IllustratedAvatarView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stageGlow = createStageGlow();
    private final Paint presenceRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static Paint createStageGlow() {
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setShader(new android.graphics.RadialGradient(0f,0f,1f,
                new int[]{0xB02256D8,0x762049B4,0x280F2A9A,0x00080C2E},
                new float[]{0f,.35f,.7f,1f},android.graphics.Shader.TileMode.CLAMP));
        return glow;
    }
    private final IllustratedAvatarRenderer portrait;
    private final IllustratedBedRenderer bed;
    private final CorePoseRenderer poses;
    private final RealisticSpriteRenderer realistic;
    private final AvatarManifestationTimeline manifestation = new AvatarManifestationTimeline();
    private final AvatarManifestationRenderer manifestationArt = new AvatarManifestationRenderer();
    private final AvatarManifestationSound manifestationSound = new AvatarManifestationSound();
    private final AvatarMotionController motion = AvatarMotionController.get();
    private final AvatarStore store;
    private final AvatarWardrobeStore wardrobe;
    private static final AvatarLocomotion locomotion = new AvatarLocomotion();
    private final GestureDetector stageGestures;
    private boolean immersive;
    private boolean overlay, animationEnabled = true, attached;
    private boolean rotating;
    private final AvatarMonitorPreview growthPreview=new AvatarMonitorPreview();
    private android.graphics.Bitmap growthBitmap;
    private final Paint growthPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private float growthDownX,growthDownY;
    private boolean growthTracking;
    /** ¿Tiene esta vista encendido el sensor de giro para el relieve 3D? */
    private boolean tilting;
    private final int touchSlop;
    private Runnable frameListener;
    private float phase;
    private final Runnable changed = () -> { normalizePoseForWardrobe(); updateDescription(); invalidate(); };
    // PCM capture may start/end on a worker; always read the live state on the UI thread.
    private final Runnable captureChanged = () -> post(() -> {
        if (attached) { updateDescription(); invalidate(); }
    });
    private final Runnable frame = new Runnable() {
        @Override public void run() {
            if (!attached || !animationEnabled || !isShown() || getWindowVisibility() != VISIBLE) return;
            long now = SystemClock.uptimeMillis();
            store.advance(now);
            locomotion.advance(now,store.state().getX(),store.state().getPose()==AvatarState.Pose.WALKING,
                    AvatarBodyVersions.PREVIEW.equals(AvatarBodyVersions.selected(getContext())));
            motion.advance(now);
            AstralBody.get().advance(now, motion.snapshot(), store.state().getX(), store.state().getPose());
            phase = (now % 60000L) / 1000f;
            if (frameListener != null) frameListener.run();
            invalidate();
            postDelayed(this, 33);
        }
    };

    public IllustratedAvatarView(Context context) { this(context, null); }
    public IllustratedAvatarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        store = AvatarStore.get(context);
        wardrobe = AvatarWardrobeStore.get(context);
        portrait = new IllustratedAvatarRenderer(context);
        bed = new IllustratedBedRenderer(context);
        poses = new CorePoseRenderer(context, changed);
        realistic = new RealisticSpriteRenderer(context);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        stageGestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onDoubleTap(MotionEvent event) { performClick(); return true; }
            @Override public void onLongPress(MotionEvent event) { if (!rotating) performLongClick(); }
            @Override public boolean onScroll(MotionEvent down, MotionEvent now, float dx, float dy) {
                // Agarrar y girar a Salve con el dedo (solo cuerpo realista, de pie, en la sala).
                if (growthPreview.active()) return true; // preview uses the same discrete reviewed views as the gallery
                if (down == null || now == null || !RealisticSpriteRenderer.supports(wardrobe.selected())) return false;
                float moved = now.getX() - down.getX();
                if (!rotating && (Math.abs(moved) < touchSlop || Math.abs(moved) <= Math.abs(now.getY() - down.getY())))
                    return false;                       // aún no es un giro claramente horizontal
                rotating = true;
                // Un arrastre de ~1,4 anchos del avatar = una vuelta completa; a la derecha, gira hacia su perfil derecho.
                realistic.grabRotate(moved / Math.max(1f, getWidth() * 1.4f));
                invalidate();
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent event) {
                // Tocar un lado: se orienta y va hacia ahí (si nadie usa el avatar como botón de entrada).
                if (hasOnClickListeners()) { performClick(); return true; }
                orientToward(event.getX());
                return true;
            }
        });
        setFocusable(true);
        setClickable(true);
        updateDescription();
    }
    private void cancelManifestation() {
        if (manifestation != null) manifestation.cancel();
        if (manifestationSound != null) manifestationSound.stop();
    }
    public void setImmersiveMode(boolean value) {
        if (immersive && !value) {cancelManifestation();clearGrowthPreview();}
        immersive = value;
        if (value && !overlay && animationEnabled && !manifestation.finished()) {
            AvatarManifestationRenderer.prepare(getContext());
            AvatarManifestationSound.prepare(getContext());
        }
        updateDescription(); invalidate();
    }
    public void setOverlayMode(boolean value) { if (value) {cancelManifestation();clearGrowthPreview();} overlay = value; restartFrames(); invalidate(); }
    public void setFrameListener(Runnable listener) { frameListener = listener; }
    public void setAnimationEnabled(boolean value) {
        if (!value) cancelManifestation();
        animationEnabled = value; restartFrames(); invalidate();
    }
    private void restartFrames() {
        if (frame == null) return;
        removeCallbacks(frame);
        boolean running = attached && animationEnabled && isShown() && getWindowVisibility() == VISIBLE;
        if (running) post(frame);
        // Relieve 3D: el giroscopio solo está encendido mientras su figura se ve (y no en la burbuja flotante).
        boolean tilt = running && !overlay;
        if (tilt != tilting) {
            tilting = tilt;
            if (tilt) AvatarTiltSensor.acquire(getContext()); else AvatarTiltSensor.release();
        }
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow(); attached = true; store.addListener(changed); motion.addListener(changed);
        salve.core.voice.VoiceCaptureIndicator.current().addListener(captureChanged);
        updateDescription();
        wardrobe.addListener(changed);portrait.addListener(changed);poses.attach();realistic.addListener(changed);restartFrames();
    }
    @Override protected void onDetachedFromWindow() {
        cancelManifestation(); clearGrowthPreview(); attached = false; removeCallbacks(frame); store.removeListener(changed);
        salve.core.voice.VoiceCaptureIndicator.current().removeListener(captureChanged);
        if (tilting) { tilting = false; AvatarTiltSensor.release(); } motion.removeListener(changed);
        wardrobe.removeListener(changed);portrait.removeListener(changed);poses.detach();realistic.removeListener(changed);store.save();
        super.onDetachedFromWindow();
    }
    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (manifestation != null && immersive && !isShown()) cancelManifestation();
        restartFrames();
    }
    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (manifestation != null && immersive && visibility != VISIBLE) cancelManifestation();
        restartFrames();
    }
    private void updateDescription() {
        AvatarState s = store.state();
        if(growthPreview.active()){
            AvatarGrowthCatalog.Entry entry=AvatarGrowthCatalog.find(growthPreview.stage());
            AvatarGrowthTurnaround.Frame f=AvatarGrowthTurnaround.frame(growthPreview.stage(),growthPreview.angleIndex());
            setContentDescription(entry.label+" · "+(f==null?"Frontal":f.label)+" · comparación visual. Arrastre largo para otra etapa.");
            return;
        }
        setContentDescription("Salve, " + AvatarBodyCue.label(s.getPose())
                + (immersive ? ". Doble toque para conversar; mantén pulsado para hablar por voz; opciones en el botón de arriba. " : ", avatar ilustrado. ")
                + (motion.snapshot().speaking ? "Hablando." :
                salve.core.voice.VoiceCaptureIndicator.current().isActive() ? "Microfono listo; escuchando." :
                motion.snapshot().listening ? "Preparando o procesando la voz." : ""));
    }
    private void normalizePoseForWardrobe() {
        if (wardrobe != null && store != null && AvatarBodyCue.referenceFor(store.state().getPose()) != null
                && !"core".equals(wardrobe.selected().template)) store.change(AvatarState::wake);
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (overlay) return super.onTouchEvent(event);
        if (immersive) {
            cancelManifestation(); invalidate();
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                growthDownX=event.getX();growthDownY=event.getY();growthTracking=true;
            }else if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_CANCEL){
                growthTracking=false;
            }
            if(action==MotionEvent.ACTION_UP&&growthTracking){
                GrowthGalleryGesture.Result g=GrowthGalleryGesture.classify(event.getX()-growthDownX,event.getY()-growthDownY,getWidth(),getResources().getDisplayMetrics().density);
                growthTracking=false;
                boolean stageChange=g==GrowthGalleryGesture.Result.STAGE_NEXT||g==GrowthGalleryGesture.Result.STAGE_PREVIOUS;
                boolean previewTurn=growthPreview.active()&&(g==GrowthGalleryGesture.Result.TURN_NEXT||g==GrowthGalleryGesture.Result.TURN_PREVIOUS);
                if((stageChange||previewTurn)&&growthEligible()){
                    MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
                    stageGestures.onTouchEvent(cancel);cancel.recycle();
                    if(rotating){realistic.releaseRotate();rotating=false;}
                    if(growthPreview.handle(g,true))loadGrowthPreview();
                    updateDescription();invalidate();return true;
                }
            }
            stageGestures.onTouchEvent(event);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (rotating) { realistic.releaseRotate(); rotating = false; invalidate(); }
            }
            return true;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            // A host screen may use the character as the entry point to the room.
            if (hasOnClickListeners()) { performClick(); return true; }
            orientToward(event.getX());
            performClick(); return true;
        }
        return true;
    }
    /** Se orienta (y camina) hacia el punto tocado, de modo que gira para mirar hacia ahí. */
    private void orientToward(float x) {
        float target;
        if (immersive) {
            target = -0.6f + (x / Math.max(1f, getWidth())) * 2.2f;
        } else {
            float scale = Math.min(getWidth() / 320f, getHeight() / 280f);
            float left = (getWidth() - 320f * scale) / 2f;
            target = ((x - left) / Math.max(.001f, scale) - 88f) / 144f;
        }
        store.change(s -> s.walkTo(target));
    }
    @Override public boolean performClick() { clearGrowthPreview();super.performClick(); return true; }
    @Override public boolean performLongClick() { clearGrowthPreview();return super.performLongClick(); }

    private boolean growthEligible(){
        AvatarState state=store.state();AvatarMotion.Snapshot e=motion.snapshot();
        boolean waking=state.hasBed()&&RealisticSpriteRenderer.supports(wardrobe.selected())&&state.getPose()==AvatarState.Pose.IDLE&&realistic.wakingInBed();
        return AvatarMonitorPreview.eligible(immersive,overlay,state.getPose()==AvatarState.Pose.IDLE,
            e.listening||e.thinking||e.speaking||e.gesture!=AvatarMotion.Gesture.NONE||salve.core.voice.VoiceCaptureIndicator.current().isActive(),waking);
    }
    private void clearGrowthPreview(){
        boolean changed=growthPreview.reset();
        if(growthBitmap!=null){growthBitmap.recycle();growthBitmap=null;}
        if(changed){updateDescription();invalidate();}
    }
    private void loadGrowthPreview(){
        if(growthBitmap!=null){growthBitmap.recycle();growthBitmap=null;}
        if(!growthPreview.active())return;
        AvatarGrowthTurnaround.Frame f=AvatarGrowthTurnaround.frame(growthPreview.stage(),growthPreview.angleIndex());
        if(f==null){clearGrowthPreview();return;}
        try(java.io.InputStream in=getContext().getAssets().open(f.asset)){
            android.graphics.BitmapFactory.Options opt=new android.graphics.BitmapFactory.Options();
            opt.inScaled=false;opt.inSampleSize=Math.max(f.width,f.height)>1536?2:1;
            growthBitmap=android.graphics.BitmapFactory.decodeStream(in,null,opt);
        }catch(Exception missing){clearGrowthPreview();}
        if(growthBitmap==null)clearGrowthPreview();
    }
    private boolean drawGrowthPreview(Canvas canvas){
        if(!growthPreview.active())return false;
        if(!growthEligible()||growthBitmap==null||growthBitmap.isRecycled()){clearGrowthPreview();return false;}
        AvatarGrowthTurnaround.Frame f=AvatarGrowthTurnaround.frame(growthPreview.stage(),growthPreview.angleIndex());
        AvatarGrowthTurnaround.Placement p=AvatarGrowthTurnaround.place(growthPreview.stage(),growthPreview.angleIndex(),getWidth(),getHeight());
        if(f==null||p==null)return false;
        float ratio=AvatarMonitorPreview.heightRatio(growthPreview.stage());
        AvatarStageLayout layout=AvatarStageLayout.fit(getWidth(),getHeight(),.5f);
        float scale=p.scale*ratio;
        float cx=getWidth()/2f, floor=layout.floor;
        float h=(f.bottom-f.top)*scale;
        float y=floor-h*.65f;
        canvas.save();canvas.translate(cx,y);canvas.scale(h*.75f,h*.8f);canvas.drawCircle(0,0,1f,stageGlow);canvas.restore();
        presenceRing.setStyle(Paint.Style.STROKE);presenceRing.setStrokeWidth(getResources().getDisplayMetrics().density);
        presenceRing.setColor(0x704681D1);canvas.drawCircle(cx,y,h*.33f,presenceRing);
        presenceRing.setColor(0x504681D1);canvas.drawCircle(cx,y,h*.33f*(112f/152f),presenceRing);
        canvas.save();canvas.translate(cx-f.centerX*scale,floor-f.bottom*scale);
        canvas.scale(scale*f.width/growthBitmap.getWidth(),scale*f.height/growthBitmap.getHeight());
        canvas.drawBitmap(growthBitmap,0f,0f,growthPaint);canvas.restore();
        AvatarGrowthCatalog.Entry entry=AvatarGrowthCatalog.find(growthPreview.stage());
        float density=getResources().getDisplayMetrics().scaledDensity;
        growthPaint.setColor(0xFFCEE7FF);growthPaint.setTextSize(13*density);growthPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(entry.label+" · "+f.angle+"° · "+AvatarGrowthTurnaround.frames(growthPreview.stage()).size()+"/8 vistas",cx,22*density,growthPaint);
        growthPaint.setTextSize(11*density);canvas.drawText("Comparación visual · arrastre largo para cambiar",cx,39*density,growthPaint);
        growthPaint.setColor(Color.WHITE);return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        AvatarState s = store.state();
        portrait.selectWardrobe(wardrobe.selected());
        AvatarMotion.Snapshot expression = motion.snapshot();
        if (immersive && !overlay) { if(!drawGrowthPreview(canvas))drawStage(canvas,s,expression); return; }
        float worldWidth = overlay ? 220f : 320f;
        float scale = Math.min(getWidth() / worldWidth, getHeight() / 280f);
        canvas.save();
        canvas.translate((getWidth() - worldWidth * scale) / 2f, (getHeight() - 280f * scale) / 2f);
        canvas.scale(scale, scale);
        if (!overlay) drawRoom(canvas);
        float floor = 252f;
        float bedX = overlay ? 110f : 206f;
        if (s.hasBed()) bed.draw(canvas, bedX, floor, false);
        if (s.getPose() == AvatarState.Pose.SLEEPING) {
            canvas.save();
            canvas.translate(bedX + 90f, floor - 41f);
            canvas.rotate(-90f);
            drawPortrait(canvas, expression, 171f, 0, true);
            canvas.restore();
            bed.draw(canvas, bedX, floor, true);
            text(canvas, "z", bedX + 48, floor - 72 - (float) Math.sin(phase) * 3, 15, 0xFFA8DADD);
            text(canvas, "z", bedX + 61, floor - 90, 11, 0xFFA8DADD);
        } else {
            float x = overlay ? 110f : 88f + s.getX() * 144f;
            float stride = locomotion.stride();
            canvas.save();
            canvas.translate(x, floor - locomotion.lift() * .7f);
            // A frontal drawing keeps its actual handedness; direction is scene movement, not a flip.
            drawPortrait(canvas, expression, overlay ? 244f : 226f, stride, false);
            canvas.restore();
        }
        canvas.restore();
    }
    private void drawStage(Canvas canvas, AvatarState state, AvatarMotion.Snapshot expression) {
        AvatarStageLayout layout = AvatarStageLayout.fit(getWidth(), getHeight(), state.getX());
        if (layout.height <= 0) return;
        boolean sleeping = state.getPose() == AvatarState.Pose.SLEEPING;
        boolean realisticBody = RealisticSpriteRenderer.supports(wardrobe.selected());
        // Recién despierta sigue un momento en la cama abriendo los ojos antes de levantarse.
        boolean waking = !sleeping && realisticBody && state.hasBed() && realistic.wakingInBed();
        AvatarManifestationTimeline.Frame entrance = null;
        if (!manifestation.finished()) {
            boolean motionAllowed = animationEnabled && (android.os.Build.VERSION.SDK_INT < 26
                    || android.animation.ValueAnimator.areAnimatorsEnabled());
            boolean idle = attached && isShown() && getWindowVisibility() == VISIBLE && motionAllowed
                    && realisticBody && state.getPose() == AvatarState.Pose.IDLE && !state.hasBed()
                    && !expression.listening && !expression.thinking && !expression.speaking
                    && !salve.core.voice.VoiceCaptureIndicator.current().isActive()
                    && expression.gesture == AvatarMotion.Gesture.NONE && !rotating;
            if (idle) {
                AvatarManifestationRenderer.prepare(getContext());
                AvatarManifestationSound.prepare(getContext());
            }
            entrance = manifestation.advance(SystemClock.uptimeMillis(), idle,
                    idle && AvatarManifestationRenderer.ready() && realistic.hasReadyBody());
            if (entrance != null) manifestationSound.follow(getContext(), manifestation.started(), entrance.progress);
            else manifestationSound.stop();
        }
        // Cobalt soft light follows the actual avatar (including the sleeping bed), not a fixed point.
        boolean inBed = sleeping || waking;
        float glowX = inBed ? layout.bedCenterX : layout.centerX;
        float glowY = inBed ? layout.bedFloor(getHeight(), true) - 48f * layout.bedScale : layout.floor - layout.height * .58f;
        canvas.save();
        canvas.translate(glowX, glowY);
        canvas.scale(layout.height * .56f, layout.height * (inBed ? .48f : .76f));
        canvas.drawCircle(0f,0f,1f,stageGlow);
        canvas.restore();
        // Restore the two fine rings from the original monitor, above the soft glow
        // and behind the sprite. They mark her actual position as she moves or rests.
        float ringX = layout.presenceCenterX(inBed);
        float ringY = layout.presenceCenterY(getHeight(), inBed);
        presenceRing.setStyle(Paint.Style.STROKE);
        presenceRing.setStrokeWidth(getResources().getDisplayMetrics().density);
        presenceRing.setColor(0x704681D1);
        canvas.drawCircle(ringX, ringY, layout.presenceOuterRadius(getHeight()), presenceRing);
        presenceRing.setColor(0x504681D1);
        canvas.drawCircle(ringX, ringY, layout.presenceInnerRadius(getHeight()), presenceRing);
        if (state.hasBed()) {
            canvas.save();
            canvas.translate(layout.bedCenterX, layout.bedFloor(getHeight(), sleeping || waking));
            canvas.scale(layout.bedScale, layout.bedScale);
            bed.draw(canvas, 0, 0, false);
            boolean lying = sleeping && realisticBody && realistic.drawLying(canvas);
            if (waking && !realistic.drawWaking(canvas)) waking = false;
            if (lying) {
                // Su propia ilustración durmiendo, encima de las sábanas (sin tapar con el edredón).
                poses.select(null);
                text(canvas, "z", -18, -118 - (float) Math.sin(phase) * 3, 15, 0xFFA8DADD);
                text(canvas, "z", -4, -136, 11, 0xFFA8DADD);
            } else if (sleeping) {
                canvas.save(); canvas.translate(90, -41); canvas.rotate(-90);
                drawPortrait(canvas, expression, 171, 0, true);
                canvas.restore();
                bed.draw(canvas, 0, 0, true);
            }
            if (sleeping && !lying) {
                text(canvas, "z", 48, -72 - (float) Math.sin(phase) * 3, 15, 0xFFA8DADD);
                text(canvas, "z", 61, -90, 11, 0xFFA8DADD);
            }
            canvas.restore();
        }
        if (!sleeping && !waking) {
            // A quiet contact shadow replaces the permanent room furniture.
            float radius = layout.height * .14f;
            if (entrance == null) {
                oval(canvas, layout.centerX - radius, layout.floor - 6,
                        layout.centerX + radius, layout.floor + 2, 0x28000000);
            }
            canvas.save();
            canvas.translate(layout.centerX, layout.floor - locomotion.lift() * layout.height / 330f);
            if (entrance == null) {
                drawPortrait(canvas, expression, layout.height, locomotion.stride(), false);
            } else {
                manifestationArt.drawPlatform(canvas, entrance, layout.height, getHeight() - layout.floor);
                if (entrance.reveal > 0) {
                    canvas.save();
                    if (entrance.reveal < 1f) canvas.clipRect(-layout.height, -layout.height * entrance.reveal,
                            layout.height, layout.height * .1f);
                    drawPortrait(canvas, expression, layout.height, locomotion.stride(), false);
                    canvas.restore();
                }
                manifestationArt.drawEnergy(canvas, entrance, layout.height);
            }
            canvas.restore();
        }
    }

    private void drawPortrait(Canvas canvas, AvatarMotion.Snapshot expression, float height, float stride, boolean sleeping) {
        AvatarState.Pose body = store.state().getPose();
        AvatarDesignSpec design = wardrobe.selected();
        if (RealisticSpriteRenderer.supports(design)
                && realistic.draw(canvas, store.state(), expression, AstralBody.get().snapshot(), height,
                        locomotion.phase(), phase, sleeping)) {
            poses.select(null);
            return;
        }
        String id = sleeping ? null : AvatarBodyCue.referenceFor(body);
        // These original pose views belong to the core suit only. Never silently change clothing.
        if (!"core".equals(wardrobe.selected().template)) id = null;
        poses.select(id);
        if (id != null && poses.draw(canvas, id, expression, height)) return;
        canvas.save();
        if (!sleeping && AvatarBodyCue.isDance(body)) {
            float tempo = body == AvatarState.Pose.DANCE_POP ? 5.8f : 3.6f;
            canvas.rotate((float)Math.sin(phase * tempo) * 2.3f, 0, -height * .42f);
            stride = (float)Math.sin(phase * tempo) * .6f;
        }
        canvas.translate(-height / 3f, -height);
        canvas.scale(height / 1536f, height / 1536f);
        portrait.draw(canvas, expression, stride, sleeping);
        canvas.restore();
    }
    private void drawRoom(Canvas c) {
        rounded(c, 0, 0, 320, 280, 22, 0xFF151E30);
        rounded(c, 24, 25, 118, 132, 18, 0xFF25374B);
        rounded(c, 30, 31, 112, 126, 14, 0xFF0E1629);
        circle(c, 89, 54, 13, 0xFFEEE3B2);
        circle(c, 95, 49, 12, 0xFF0E1629);
        circle(c, 49, 58, 1.5f, Color.WHITE); circle(c, 74, 92, 1.5f, Color.WHITE);
        line(c, 71, 30, 71, 126, 3, 0xFF314C5F);
        line(c, 30, 81, 112, 81, 3, 0xFF314C5F);
        rounded(c, 0, 226, 320, 280, 20, 0xFF202C3F);
        oval(c, 35, 233, 290, 268, 0xFF304859);
        rounded(c, 255, 100, 291, 145, 9, 0xFFBFA885);
        line(c, 273, 115, 273, 73, 3, 0xFF80B8A0);
        oval(c, 250, 75, 274, 92, 0xFF67A394);
        oval(c, 272, 63, 294, 81, 0xFF88BBA1);
    }
    private void color(int color) { paint.setColor(color); paint.setStyle(Paint.Style.FILL); }
    private void rounded(Canvas c,float l,float t,float r,float b,float radius,int color) { color(color); c.drawRoundRect(l,t,r,b,radius,radius,paint); }
    private void oval(Canvas c,float l,float t,float r,float b,int color) { color(color); c.drawOval(l,t,r,b,paint); }
    private void circle(Canvas c,float x,float y,float radius,int color) { color(color); c.drawCircle(x,y,radius,paint); }
    private void line(Canvas c,float x,float y,float xx,float yy,float width,int color) {
        color(color); paint.setStrokeWidth(width); paint.setStrokeCap(Paint.Cap.ROUND); c.drawLine(x,y,xx,yy,paint);
    }
    private void text(Canvas c,String value,float x,float y,float size,int color) { color(color); paint.setTextSize(size); c.drawText(value,x,y,paint); }
}
