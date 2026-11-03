/*
 * Copyright (C) 2026 Parisi Alessandro - alessandro.parisi406@gmail.com
 * This file is part of VirtualizedFX (https://github.com/palexdev/VirtualizedFX)
 *
 * VirtualizedFX is free software: you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public License
 * as published by the Free Software Foundation; either version 3 of the License,
 * or (at your option) any later version.
 *
 * VirtualizedFX is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with VirtualizedFX. If not, see <http://www.gnu.org/licenses/>.
 */

package io.github.palexdev.virtualizedfx.base;

import java.util.*;

import io.github.palexdev.mfxcore.base.Disposable;
import io.github.palexdev.mfxcore.observables.When;
import io.github.palexdev.mfxeffects.animations.Animations;
import io.github.palexdev.mfxeffects.animations.Animations.KeyFrames;
import io.github.palexdev.mfxeffects.animations.Animations.TimelineBuilder;
import io.github.palexdev.virtualizedfx.cells.base.VFXCell;
import javafx.animation.Animation;
import javafx.animation.AnimationTimer;
import javafx.animation.Interpolator;
import javafx.animation.KeyValue;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.event.EventTarget;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.DragEvent;
import javafx.scene.input.MouseEvent;

import static io.github.palexdev.mfxcore.input.WhenEvent.intercept;
import static io.github.palexdev.mfxcore.observables.When.onInvalidated;

/// Scrolls a [VFXContainer] when a drag gesture approaches its edges, and brings cells into view when they receive
/// keyboard focus. What it reacts to is expressed by the enabled [Feature]s.
public class VFXAutoScroller {

    //================================================================================
    // Features
    //================================================================================

    public enum Feature {
        /// Scrolls while a drag-and-drop gesture is near the container's edges, faster the further past them it goes.
        DND_SCROLL,
        /// Same as [#DND_SCROLL] but for press-drag-release gestures started inside the container, e.g. rubber-band
        /// selection. Off by default, since it would also react to drags of controls inside cells.
        MOUSE_DRAG_SCROLL,
        /// Scrolls a cell into view when it receives visible (keyboard) focus, see [#scrollIntoView(Node)].
        FOCUS_SCROLL
    }

    //================================================================================
    // Properties
    //================================================================================

    private static final double INTENT_TOLERANCE = 4.0;
    private static final double MIN_INTO_VIEW_MILLIS = 150.0;
    private static final double MAX_INTO_VIEW_MILLIS = 400.0;
    private static final Interpolator EASE_OUT_CUBIC = Interpolator.ofSpline(0.33, 1.0, 0.68, 1.0);

    private final Node node;
    private final VFXContainer<?> container;

    private final Set<Feature> features = EnumSet.of(Feature.DND_SCROLL, Feature.FOCUS_SCROLL);
    private final ObjectProperty<Insets> viewportInsets = new SimpleObjectProperty<>(Insets.EMPTY);
    private double bandSize = 48.0;
    private double maxSpeed = 5000.0;
    private boolean animated = true;

    private final Axis vAxis = new Axis();
    private final Axis hAxis = new Axis();
    private final AnimationTimer edgeTimer = new AnimationTimer() {
        @Override
        public void handle(long now) {
            onFrame(now);
        }
    };
    private boolean edgeScrolling = false;
    private long lastFrame = 0;
    private boolean pressedInside = false;

    private Animation intoViewAnimation;
    private double vTarget;
    private double hTarget;

    private final List<Disposable> disposables = new ArrayList<>();
    private When<?> sceneWatcher;

    //================================================================================
    // Constructors
    //================================================================================

    public <C extends Node & VFXContainer<?>> VFXAutoScroller(C container) {
        this.node = container;
        this.container = container;
        refresh();
    }

    //================================================================================
    // Methods
    //================================================================================

    /// Enables the given features, all of them if none is given.
    public VFXAutoScroller enable(Feature... features) {
        Collections.addAll(this.features, features.length == 0 ? Feature.values() : features);
        refresh();
        return this;
    }

    /// Disables the given features. When none is left, everything is uninstalled until a feature is enabled again.
    public VFXAutoScroller disable(Feature... features) {
        for (Feature f : features) this.features.remove(f);
        refresh();
        return this;
    }

    /// Disables all the features, see [#disable(Feature...)].
    public VFXAutoScroller disable() {
        features.clear();
        refresh();
        return this;
    }

    public boolean isEnabled(Feature feature) {
        return features.contains(feature);
    }

    /// Feeds the edge scroll with a pointer position in the container's local coordinates. Meant for gestures not
    /// covered by the [Feature]s, call [#stop()] when the gesture ends.
    public void edgeScroll(double x, double y) {
        Bounds b = node.getLayoutBounds();
        Insets in = viewportInsets();
        vAxis.update(y, x, in.getTop(), b.getHeight() - in.getBottom(), b.getWidth());
        hAxis.update(x, y, in.getLeft(), b.getWidth() - in.getRight(), b.getHeight());
        if (!vAxis.armed && !hAxis.armed) return;
        stopIntoView();
        if (!edgeScrolling) {
            edgeScrolling = true;
            lastFrame = 0;
            edgeTimer.start();
        }
    }

    /// Stops the edge scroll, if any, and resets the intent of both axes.
    public void stop() {
        edgeTimer.stop();
        edgeScrolling = false;
        vAxis.reset();
        hAxis.reset();
    }

    /// Delegates to [#scrollIntoView(Node, boolean)] with [#isAnimated()].
    public void scrollIntoView(Node target) {
        scrollIntoView(target, animated);
    }

    /// Scrolls by the minimum amount that makes the given node fully visible. While an animation is in progress,
    /// visibility is computed against where the animation is going, so that repeated calls retarget it instead of
    /// accumulating offsets.
    public void scrollIntoView(Node target, boolean animate) {
        Bounds b = node.sceneToLocal(target.localToScene(target.getLayoutBounds()));
        Bounds lb = node.getLayoutBounds();
        Insets in = viewportInsets();
        boolean running = Animations.isPlaying(intoViewAnimation);
        double vFrom = container.getVPos();
        double hFrom = container.getHPos();
        double vPending = running ? vTarget : vFrom;
        double hPending = running ? hTarget : hFrom;
        double v = Math.clamp(
            intoViewPos(vPending, vFrom, b.getMinY(), b.getMaxY(), in.getTop(), lb.getHeight() - in.getBottom()),
            0.0, container.getMaxVScroll()
        );
        double h = Math.clamp(
            intoViewPos(hPending, hFrom, b.getMinX(), b.getMaxX(), in.getLeft(), lb.getWidth() - in.getRight()),
            0.0, container.getMaxHScroll()
        );
        if (v == vPending && h == hPending) return;

        stopIntoView();
        if (!animate) {
            container.setVPos(v);
            container.setHPos(h);
            return;
        }

        vTarget = v;
        hTarget = h;
        if (running) {
            vFrom = Math.clamp(vFrom, v - b.getHeight(), v + b.getHeight());
            hFrom = Math.clamp(hFrom, h - b.getWidth(), h + b.getWidth());
            container.setVPos(vFrom);
            container.setHPos(hFrom);
        }
        double distance = Math.max(Math.abs(v - vFrom), Math.abs(h - hFrom));
        double millis = Math.clamp(Math.sqrt(distance) * 1000.0 / 60.0, MIN_INTO_VIEW_MILLIS, MAX_INTO_VIEW_MILLIS);
        intoViewAnimation = TimelineBuilder.build()
            .add(KeyFrames.of(millis,
                new KeyValue(container.vPosProperty(), v, EASE_OUT_CUBIC),
                new KeyValue(container.hPosProperty(), h, EASE_OUT_CUBIC)
            ))
            .getAnimation();
        intoViewAnimation.play();
    }

    private void refresh() {
        if (features.isEmpty()) {
            uninstall();
            stopIntoView();
            if (sceneWatcher != null) sceneWatcher.dispose();
            sceneWatcher = null;
            return;
        }
        if (sceneWatcher != null) {
            install(node.getScene());
            return;
        }
        sceneWatcher = onInvalidated(node.sceneProperty())
            .then(this::install)
            .executeNow()
            .listen();
    }

    private void install(Scene scene) {
        uninstall();
        if (scene == null) return;
        if (features.contains(Feature.DND_SCROLL))
            Collections.addAll(disposables,
                intercept(scene, DragEvent.DRAG_OVER).handle(e -> onPointer(e.getSceneX(), e.getSceneY())).asFilter().register(),
                intercept(scene, DragEvent.DRAG_DROPPED).handle(_ -> stop()).asFilter().register(),
                intercept(scene, DragEvent.DRAG_EXITED).handle(_ -> stop()).asFilter().register()
            );
        if (features.contains(Feature.MOUSE_DRAG_SCROLL))
            Collections.addAll(disposables,
                intercept(scene, MouseEvent.MOUSE_PRESSED).handle(e -> pressedInside = isInside(e.getTarget())).asFilter().register(),
                intercept(scene, MouseEvent.MOUSE_DRAGGED).condition(_ -> pressedInside)
                    .handle(e -> onPointer(e.getSceneX(), e.getSceneY())).asFilter().register(),
                intercept(scene, MouseEvent.MOUSE_RELEASED).handle(_ -> {
                    pressedInside = false;
                    stop();
                }).asFilter().register()
            );

        if (features.contains(Feature.FOCUS_SCROLL))
            disposables.add(onInvalidated(scene.focusOwnerProperty()).then(this::onFocusOwner).listen());
    }

    private void uninstall() {
        disposables.forEach(Disposable::dispose);
        disposables.clear();
        pressedInside = false;
        stop();
    }

    private void onPointer(double sceneX, double sceneY) {
        Point2D p = node.sceneToLocal(sceneX, sceneY);
        edgeScroll(p.getX(), p.getY());
    }

    private void onFrame(long now) {
        double dt = lastFrame == 0 ? 0.0 : (now - lastFrame) / 1_000_000_000.0;
        lastFrame = now;
        if (!vAxis.armed && !hAxis.armed) {
            edgeTimer.stop();
            edgeScrolling = false;
            return;
        }
        if (vAxis.armed && container.getMaxVScroll() > 0) container.setVPos(container.getVPos() + vAxis.speed() * dt);
        if (hAxis.armed && container.getMaxHScroll() > 0) container.setHPos(container.getHPos() + hAxis.speed() * dt);
    }

    private void onFocusOwner(Node owner) {
        if (owner == null || owner == node || !owner.isFocusVisible() || !node.isFocusWithin()) return;
        Node n = owner;
        while (n != null && n != node && !(n instanceof VFXCell<?>)) n = n.getParent();
        if (n == null) return;
        scrollIntoView(n != node ? n : owner);
    }

    private void stopIntoView() {
        if (intoViewAnimation != null) intoViewAnimation.stop();
    }

    private boolean isInside(EventTarget target) {
        for (Node n = target instanceof Node t ? t : null; n != null; n = n.getParent()) {
            if (n == node) return true;
        }
        return false;
    }

    private static double intoViewPos(double pending, double current, double min, double max, double start, double end) {
        double shift = pending - current;
        double tMin = min - shift;
        double tMax = max - shift;
        if (tMax - tMin >= end - start) return tMax > start && tMin < end ? pending : pending + tMin - start;
        if (tMin < start) return pending + tMin - start;
        if (tMax > end) return pending + tMax - end;
        return pending;
    }

    //================================================================================
    // Getters/Setters
    //================================================================================

    public Set<Feature> features() {
        return Collections.unmodifiableSet(features);
    }

    public Insets viewportInsets() {
        return viewportInsets.get();
    }

    /// Specifies the part of the container that is not part of the scrollable viewport, e.g. the table's header.
    /// Bands and visibility are computed within the remaining area.
    public ObjectProperty<Insets> viewportInsetsProperty() {
        return viewportInsets;
    }

    public VFXAutoScroller viewportInsets(Insets insets) {
        viewportInsets.set(insets);
        return this;
    }

    public double bandSize() {
        return bandSize;
    }

    /// Size of the edge bands. Capped at a quarter of the viewport, so that small containers keep a still area.
    public VFXAutoScroller bandSize(double bandSize) {
        this.bandSize = bandSize;
        return this;
    }

    public double maxSpeed() {
        return maxSpeed;
    }

    /// Speed in px/s reached one band size past the edge. At the edge it's a quarter of it.
    public VFXAutoScroller maxSpeed(double maxSpeed) {
        this.maxSpeed = maxSpeed;
        return this;
    }

    public boolean isAnimated() {
        return animated;
    }

    /// Whether [#scrollIntoView(Node)] and [Feature#FOCUS_SCROLL] animate or jump.
    public VFXAutoScroller animated(boolean animated) {
        this.animated = animated;
        return this;
    }

    //================================================================================
    // Internal Classes
    //================================================================================

    private class Axis {
        private int band = 0;
        private boolean armed = false;
        private double anchor;
        private double last;
        private boolean hasLast = false;
        private double pos;
        private double start;
        private double end;
        private double size;

        void update(double pos, double cross, double start, double end, double crossSize) {
            this.pos = pos;
            this.start = start;
            this.end = end;
            this.size = Math.min(bandSize, (end - start) / 4.0);
            boolean inCross = cross >= -size && cross <= crossSize + size;
            int current = !inCross ? 0 : pos < start + size ? -1 : pos > end - size ? 1 : 0;
            if (current != band) {
                band = current;
                armed = false;
                anchor = hasLast ? last : pos;
            }
            last = pos;
            hasLast = true;
            if (band == 0 || armed) return;

            anchor = band < 0 ? Math.max(anchor, pos) : Math.min(anchor, pos);
            armed = anchor >= start && anchor <= end && Math.abs(pos - anchor) >= INTENT_TOLERANCE;
        }

        double speed() {
            double depth = band < 0 ? start + size - pos : pos - (end - size);
            double ratio = Math.clamp(depth / (2.0 * size), 0.0, 1.0);
            return band * maxSpeed * ratio * ratio;
        }

        void reset() {
            band = 0;
            armed = false;
            hasLast = false;
        }
    }
}
