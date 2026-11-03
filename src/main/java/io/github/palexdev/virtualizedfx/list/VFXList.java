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

package io.github.palexdev.virtualizedfx.list;

import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.function.Function;
import java.util.function.Supplier;

import io.github.palexdev.mfxcore.base.beans.range.IntegerRange;
import io.github.palexdev.mfxcore.base.properties.functional.FunctionProperty;
import io.github.palexdev.mfxcore.base.properties.styleable.StyleableBooleanProperty;
import io.github.palexdev.mfxcore.base.properties.styleable.StyleableDoubleProperty;
import io.github.palexdev.mfxcore.base.properties.styleable.StyleableIntegerProperty;
import io.github.palexdev.mfxcore.base.properties.styleable.StyleableObjectProperty;
import io.github.palexdev.mfxcore.controls.MFXBehavior;
import io.github.palexdev.mfxcore.controls.MFXControl;
import io.github.palexdev.mfxcore.controls.MFXSkinBase;
import io.github.palexdev.mfxcore.utils.fx.PropUtils;
import io.github.palexdev.mfxcore.utils.fx.StyleUtils;
import io.github.palexdev.virtualizedfx.base.VFXAutoScroller;
import io.github.palexdev.virtualizedfx.base.VFXContainer;
import io.github.palexdev.virtualizedfx.base.VFXContext;
import io.github.palexdev.virtualizedfx.base.VFXScrollable;
import io.github.palexdev.virtualizedfx.base.WithCellFactory;
import io.github.palexdev.virtualizedfx.cells.base.VFXCell;
import io.github.palexdev.virtualizedfx.controls.VFXScrollPane;
import io.github.palexdev.virtualizedfx.enums.BufferSize;
import io.github.palexdev.virtualizedfx.events.VFXContainerEvent;
import io.github.palexdev.virtualizedfx.list.VFXListHelper.HorizontalHelper;
import io.github.palexdev.virtualizedfx.list.VFXListHelper.VerticalHelper;
import io.github.palexdev.virtualizedfx.properties.CellFactory;
import io.github.palexdev.virtualizedfx.properties.VFXListStateProperty;
import io.github.palexdev.virtualizedfx.utils.ScrollParams;
import io.github.palexdev.virtualizedfx.utils.VFXCellsCache;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.css.CssMetaData;
import javafx.css.Styleable;
import javafx.css.StyleablePropertyFactory;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.shape.Rectangle;

import static io.github.palexdev.virtualizedfx.utils.ScrollParams.cells;
import static io.github.palexdev.virtualizedfx.utils.ScrollParams.pixels;
import static java.util.Objects.requireNonNull;

/// Implementation of a virtualized container to show a list of items either vertically or horizontally.
/// The default style class is: '.vfx-list'.
///
/// Extends [MFXControl], implements [VFXContainer], has its own skin implementation [VFXListSkin]
/// and a 'manager' [VFXListManager]. Uses cells of type [VFXCell].
///
/// This is a stateful component, meaning that every meaningful variable (position, size, cell size, etc.) will produce a new
/// [VFXListState] when changing. The state determines which and how items are displayed in the container.
///
/// ## State, manager and helper
///
/// The [VFXListManager] is responsible for reacting to core changes in the functionalities defined here to produce a
/// new state. It is built by [#createManager()] along with the list, and lives as long as the list does.
///
/// The state can be considered like a 'picture' of the container at a certain time. Each combination of the variables
/// that influence the way items are shown (how many, start, end, changes in the list, etc.) will produce a specific state.
/// You can access the current state through the [#stateProperty()]. The state gives crucial information about
/// the container such as the range of displayed items and the visible cells (by index and by item). If you'd like to observe
/// for changes in the displayed cells, then you want to add a listener on this property.
///
/// The container can be oriented either vertically or horizontally through the [#orientationProperty()].
/// Depending on the orientation, the layout and other computations change. Thanks to polymorphism, it's possible
/// to define a public API for such computations and implement two separate classes for each orientation, this is the
/// [VFXListHelper]. You are allowed to change the helper through the [#helperFactoryProperty()].
///
/// You are allowed to change/customize the skin, the manager and the helper as you please. BUT, beware, VFX
/// components are no joke, they are complex, make sure to read the documentation before!
///
/// ## Items and cells
///
/// - The items list is managed automatically (permutations, insertions, removals, updates). The [VFXListManager]
///   adopts a simple strategy while still trying to keep the cell updates count as low as possible to improve
///   performance. See [VFXListManager#onItemsChanged()].
/// - The function used to generate the cells, called "cellFactory", can be changed anytime, even at runtime,
///   see [VFXListManager#onCellFactoryChanged()].
/// - The component is built around the concept of a fixed cell size for all cells, this parameter can be controlled
///   through the [#cellSizeProperty()], and can also be changed anytime, see [VFXListManager#onCellSizeChanged()].
/// - Similar to the `VBox` pane, this container allows you to evenly space the cells in the viewport by setting the
///   [#spacingProperty()]. See [VFXListManager#onSpacingChanged()].
///
/// ## Scrolling
///
/// - The vertical and horizontal positions are available through the properties [#vPosProperty()] and [#hPosProperty()].
///   It could indeed be possible to use a single property for the position, but they are split for performance reasons.
/// - The virtual bounds of the container are given by the [#virtualMaxXProperty()] and the [#virtualMaxYProperty()],
///   the total number of pixels on the x-axis and on the y-axis. The virtualized axis has its value given by the
///   number of items multiplied by the cell size, the spacing is included too. The other axis has its value given by
///   the biggest (in height or width) cell in the viewport.
///
/// ## Layout
///
/// It is possible to programmatically tell the viewport to update its layout with [#requestViewportLayout()],
/// although this should never be necessary as it is handled automatically when the state changes.
///
/// ## Cache
///
/// This container makes use of a simple cache implementation, [VFXCellsCache], which avoids creating new cells when
/// needed if some are already present in it. The most crucial aspect for this kind of virtualization is to avoid
/// creating nodes, as this is the most expensive operation. Not only nodes need to be created but also added to the
/// container and then laid out. Instead, it's much more likely that the [VFXCell#updateItem(Object)] will be simple
/// and faster.
///
/// The cache does not depend on the container but on the cell factory, which makes it usable in more cases. Since it
/// can also populate itself with "empty" cells, it must know how to create them. The cache's cell factory is
/// automatically synchronized with the container's one.
///
/// @param <T> the type of items in the list
/// @param <C> the type of cells used by the container to visualize the items
@SuppressWarnings({"rawtypes", "unchecked"})
public class VFXList<T, C extends VFXCell<T>> extends MFXControl
    implements VFXContainer<T>, WithCellFactory<T, C>, VFXScrollable {

    //================================================================================
    // Properties
    //================================================================================

    private final VFXContext<T> context = new VFXContext<>(this);
    private final VFXAutoScroller autoScroller = new VFXAutoScroller(this);

    private final VFXCellsCache<T, C> cache;
    private final ListProperty<T> items = new SimpleListProperty<>(FXCollections.observableArrayList()) {
        @Override
        public void set(ObservableList<T> newValue) {
            if (newValue == null) newValue = FXCollections.observableArrayList();
            super.set(newValue);
        }
    };
    private final CellFactory<T, C> cellFactory = new CellFactory<>(context);
    private VFXListManager<T, C> manager;
    private final ReadOnlyObjectWrapper<VFXListHelper<T, C>> helper = new ReadOnlyObjectWrapper<>() {
        @Override
        public void set(VFXListHelper<T, C> newValue) {
            if (newValue == null)
                throw new NullPointerException("List helper cannot be null!");
            VFXListHelper<T, C> oldValue = get();
            if (oldValue != null) oldValue.dispose();
            super.set(newValue);
        }
    };
    private final FunctionProperty<Orientation, VFXListHelper<T, C>> helperFactory = new FunctionProperty<>(defaultHelperFactory()) {
        @Override
        public void set(Function<Orientation, VFXListHelper<T, C>> newValue) {
            if (newValue == null)
                throw new NullPointerException("List helper factory cannot be null!");
            super.set(newValue);
        }

        @Override
        protected void invalidated() {
            Orientation orientation = getOrientation();
            VFXListHelper<T, C> helper = get().apply(orientation);
            setHelper(helper);
        }
    };
    private final DoubleProperty vPos = PropUtils.clampedDoubleProperty(
        () -> 0.0,
        this::getMaxVScroll
    );
    private final DoubleProperty hPos = PropUtils.clampedDoubleProperty(
        () -> 0.0,
        this::getMaxHScroll
    );

    private final VFXListStateProperty<T, C> state = new VFXListStateProperty<>(VFXListState.INVALID);
    private final ReadOnlyBooleanWrapper needsViewportLayout = new ReadOnlyBooleanWrapper(false);

    //================================================================================
    // Constructors
    //================================================================================

    public VFXList() {
        this(FXCollections.observableArrayList(), null);
    }

    public VFXList(ObservableList<T> items, Function<T, C> cellFactory) {
        this(items, cellFactory, Orientation.VERTICAL);
    }

    public VFXList(ObservableList<T> items, Function<T, C> cellFactory, Orientation orientation) {
        setItems(items);
        setCellFactory(cellFactory);
        cache = createCache();
        setOrientation(orientation);
        initialize();
    }

    //================================================================================
    // Methods
    //================================================================================

    /// Initializes the list: sets the default style classes, then builds and installs the [VFXListManager], see
    /// [#createManager()].
    private void initialize() {
        setDefaultStyleClasses();
        manager = requireNonNull(createManager(), "List's manager cannot be null!");
        manager.install();
    }

    /// Responsible for creating the list's [VFXListManager]. Called only once, when the list is built, and the result
    /// cannot be `null`.
    ///
    /// Override this to use a custom manager. Beware, it runs during the list's construction, so it must not depend on
    /// state initialized in a subclass' constructor.
    protected VFXListManager<T, C> createManager() {
        return new VFXListManager<>(this);
    }

    /// Responsible for creating the cache instance used by this container.
    ///
    /// @see VFXCellsCache
    /// @see #cacheCapacityProperty()
    protected VFXCellsCache<T, C> createCache() {
        return new VFXCellsCache<>(cellFactory, getCacheCapacity());
    }

    /// Setter for the [#stateProperty()].
    protected void update(VFXListState<T, C> state) {
        setState(state);
    }

    /// @return the default function used to produce a [VFXListHelper] according to the container's orientation.
    protected Function<Orientation, VFXListHelper<T, C>> defaultHelperFactory() {
        return o -> (o == Orientation.VERTICAL) ?
            new VerticalHelper<>(this) :
            new HorizontalHelper<>(this);
    }

    /// Setter for the [#needsViewportLayoutProperty()].
    /// This sets the property to true, causing the default skin to recompute the cells' layout.
    public void requestViewportLayout() {
        setNeedsViewportLayout(true);
    }

    /// Clips this virtualized container to avoid content from overflowing by using a [Rectangle] node with:
    ///
    /// - the width and height bound to the list's ones
    ///
    /// - the arc width and height bound to the [#clipBorderRadiusProperty()]
    ///
    /// By default, the clip is disabled because virtualized containers are meant to be used in combination with a scroll pane
    /// which already clips its viewport. Fewer nodes, more performance.
    ///
    /// @param enable whether to enable or disable the clip
    public void clip(boolean enable) {
        if (!enable) {
            setClip(null);
            return;
        }
        if (getClip() != null) return;

        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(widthProperty());
        clip.heightProperty().bind(heightProperty());
        clip.arcWidthProperty().bind(clipBorderRadiusProperty());
        clip.arcHeightProperty().bind(clipBorderRadiusProperty());
        setClip(clip);
    }

    //================================================================================
    // Overridden Methods
    //================================================================================

    @Override
    public void update(int... indexes) {
        VFXListState<T, C> state = getState();
        if (state.isEmpty()) return;
        if (indexes.length == 0) {
            state.getCellsByIndex().values().forEach(VFXContainerEvent::update);
            return;
        }

        for (int index : indexes) {
            C c = state.getCellsByIndex().get(index);
            if (c == null) continue;
            VFXContainerEvent.update(c);
        }
    }

    @Override
    public Supplier<MFXBehavior<? extends Node>> defaultBehaviorFactory() {
        return () -> new MFXBehavior<>(this) {};
    }

    @Override
    public Supplier<MFXSkinBase<? extends Node>> defaultSkinFactory() {
        return () -> new VFXListSkin<>(this);
    }

    @Override
    public List<String> defaultStyleClasses() {
        return List.of("vfx-list");
    }

    /// {@inheritDoc}
    ///
    /// The scroll speed along the list's orientation is bound to one cell per unit, the other axis to 50 pixels per unit.
    /// See [ScrollParams].
    @Override
    public VFXScrollPane makeScrollable() {
        VFXScrollPane vsp = new VFXScrollPane(this);
        if (getOrientation() == Orientation.VERTICAL) {
            VFXScrollable.bindSpeed(vsp, cells(1), pixels(50.0));
        } else {
            VFXScrollable.bindSpeed(vsp, pixels(50.0), cells(1));
        }
        return vsp;
    }

    //================================================================================
    // Delegate Methods
    //================================================================================

    /// Delegate for [VFXCellsCache#populate()].
    public VFXList<T, C> populateCache() {
        cache.populate();
        return this;
    }

    /// Delegate for [VFXListState#getRange()]
    public IntegerRange getRange() {
        return getState().getRange();
    }

    /// Delegate for [VFXListState#getCellsByIndex()]
    public SequencedMap<Integer, C> getCellsByIndex() {
        return getState().getCellsByIndex();
    }

    /// Delegate for [VFXListState#getCellsByItem()]
    public List<Map.Entry<T, C>> getCellsByItem() {
        return getState().getCellsByItem();
    }

    /// Delegate for [VFXListHelper#virtualMaxXProperty()]
    @Override
    public ReadOnlyDoubleProperty virtualMaxXProperty() {
        return getHelper().virtualMaxXProperty();
    }

    /// Delegate for [VFXListHelper#virtualMaxYProperty()]
    @Override
    public ReadOnlyDoubleProperty virtualMaxYProperty() {
        return getHelper().virtualMaxYProperty();
    }

    /// Delegate for [VFXListHelper#maxVScrollProperty()].
    @Override
    public ReadOnlyDoubleProperty maxVScrollProperty() {
        return getHelper().maxVScrollProperty();
    }

    /// Delegate for [VFXListHelper#maxHScrollProperty()].
    @Override
    public ReadOnlyDoubleProperty maxHScrollProperty() {
        return getHelper().maxHScrollProperty();
    }

    /// Delegate for [VFXListHelper#scrollBy(double)].
    public void scrollBy(double pixels) {
        getHelper().scrollBy(pixels);
    }

    /// Delegate for [VFXListHelper#scrollToPixel(double)].
    public void scrollToPixel(double pixel) {
        getHelper().scrollToPixel(pixel);
    }

    /// Delegate for [VFXListHelper#scrollToIndex(int)].
    public void scrollToIndex(int index) {
        getHelper().scrollToIndex(index);
    }

    /// Shortcut for `scrollToIndex(0)`.
    public void scrollToFirst() {
        scrollToIndex(0);
    }

    /// Shortcut for `scrollToIndex(size() - 1)`.
    public void scrollToLast() {
        scrollToIndex(size() - 1);
    }

    //================================================================================
    // Styleable Properties
    //================================================================================

    private final StyleableDoubleProperty cellSize = new StyleableDoubleProperty(
        StyleableProperties.CELL_SIZE,
        this,
        "cellSize",
        32.0
    );

    private final StyleableDoubleProperty spacing = new StyleableDoubleProperty(
        StyleableProperties.SPACING,
        this,
        "spacing",
        0.0
    );

    private final StyleableObjectProperty<BufferSize> bufferSize = new StyleableObjectProperty<>(
        StyleableProperties.BUFFER_SIZE,
        this,
        "bufferSize",
        BufferSize.standard()
    );

    private final StyleableObjectProperty<Orientation> orientation = new StyleableObjectProperty<>(
        StyleableProperties.ORIENTATION,
        this,
        "orientation"
    ) {
        @Override
        protected void invalidated() {
            Orientation orientation = get();
            VFXListHelper<T, C> helper = getHelperFactory().apply(orientation);
            setHelper(helper);
        }
    };

    private final StyleableBooleanProperty fitToViewport = new StyleableBooleanProperty(
        StyleableProperties.FIT_TO_VIEWPORT,
        this,
        "fitToViewport",
        true
    );

    private final StyleableDoubleProperty clipBorderRadius = new StyleableDoubleProperty(
        StyleableProperties.CLIP_BORDER_RADIUS,
        this,
        "clipBorderRadius",
        0.0
    );

    private final StyleableIntegerProperty cacheCapacity = new StyleableIntegerProperty(
        StyleableProperties.CACHE_CAPACITY,
        this,
        "cacheCapacity",
        10
    ) {
        @Override
        protected void invalidated() {
            cache.setCapacity(get());
        }
    };

    public double getCellSize() {
        return cellSize.get();
    }

    /// Specifies the cells' size:
    ///
    /// - Orientation.VERTICAL: size -> height
    ///
    /// - Orientation.HORIZONTAL: size -> width
    ///
    /// Can be set in CSS via the property: '-vfx-cell-size'.
    public StyleableDoubleProperty cellSizeProperty() {
        return cellSize;
    }

    public void setCellSize(double cellSize) {
        this.cellSize.set(cellSize);
    }

    public double getSpacing() {
        return spacing.get();
    }

    /// Specifies the number of pixels between each cell.
    ///
    /// Can be set in CSS via the property: '-vfx-spacing'
    public StyleableDoubleProperty spacingProperty() {
        return spacing;
    }

    public void setSpacing(double spacing) {
        this.spacing.set(spacing);
    }

    /// {@inheritDoc}
    ///
    /// Also, the default implementation (see [VFXListHelper.VerticalHelper] or [VFXListHelper.HorizontalHelper]), adds
    /// double the number specified by the enum constant, because these buffer cells are added both at the top and at the
    /// bottom of the container. The default value is [BufferSize#MEDIUM].
    ///
    /// Can be set in CSS via the property: '-vfx-buffer-size'.
    @Override
    public StyleableObjectProperty<BufferSize> bufferSizeProperty() {
        return bufferSize;
    }

    public Orientation getOrientation() {
        return orientation.get();
    }

    /// Specifies the orientation of the container.
    ///
    /// Can be set in CSS via the property: '-vfx-orientation'.
    public StyleableObjectProperty<Orientation> orientationProperty() {
        return orientation;
    }

    public void setOrientation(Orientation orientation) {
        this.orientation.set(orientation);
    }

    public boolean isFitToViewport() {
        return fitToViewport.get();
    }

    /// Specifies whether cells should be resized to be the same size of the viewport in the opposite
    /// direction of the current [#orientationProperty()].
    ///
    /// Can be set in CSS via the property: '-vfx-fit-to-viewport'.
    public StyleableBooleanProperty fitToViewportProperty() {
        return fitToViewport;
    }

    public void setFitToViewport(boolean fitToViewport) {
        this.fitToViewport.set(fitToViewport);
    }

    public double getClipBorderRadius() {
        return clipBorderRadius.get();
    }

    /// Used by the viewport's clip to set its border radius.
    /// This is useful when you want to make a rounded container, this
    /// prevents the content from going outside the view.
    ///
    /// **Side note:** the clip is a [Rectangle], now for some fucking reason,
    /// the rectangle's arcWidth and arcHeight values used to make it round do not act like the border-radius
    /// or background-radius properties, instead their value is usually 2 / 2.5 times the latter.
    /// So, for a border radius of 5, you want this value to be at least 10/13.
    ///
    /// Can be set in CSS via the property: '-vfx-clip-border-radius'.
    public StyleableDoubleProperty clipBorderRadiusProperty() {
        return clipBorderRadius;
    }

    public void setClipBorderRadius(double clipBorderRadius) {
        this.clipBorderRadius.set(clipBorderRadius);
    }

    public int getCacheCapacity() {
        return cacheCapacity.get();
    }

    /// Specifies the maximum number of cells the cache can contain at any time. Excess will not be added to the queue and
    /// disposed immediately.
    ///
    /// Can be set in CSS via the property: '-vfx-cache-capacity'.
    public StyleableIntegerProperty cacheCapacityProperty() {
        return cacheCapacity;
    }

    public void setCacheCapacity(int cacheCapacity) {
        this.cacheCapacity.set(cacheCapacity);
    }

    //================================================================================
    // CssMetaData
    //================================================================================

    private static class StyleableProperties {
        private static final StyleablePropertyFactory<VFXList<?, ?>> FACTORY = new StyleablePropertyFactory<>(MFXControl.getClassCssMetaData());
        private static final List<CssMetaData<? extends Styleable, ?>> cssMetaDataList;

        private static final CssMetaData<VFXList<?, ?>, Number> CELL_SIZE =
            FACTORY.createSizeCssMetaData(
                "-vfx-cell-size",
                VFXList::cellSizeProperty,
                32.0
            );

        private static final CssMetaData<VFXList<?, ?>, Number> SPACING =
            FACTORY.createSizeCssMetaData(
                "-vfx-spacing",
                VFXList::spacingProperty,
                0.0
            );

        private static final CssMetaData<VFXList<?, ?>, BufferSize> BUFFER_SIZE =
            FACTORY.createEnumCssMetaData(
                BufferSize.class,
                "-vfx-buffer-size",
                VFXList::bufferSizeProperty,
                BufferSize.standard()
            );

        private static final CssMetaData<VFXList<?, ?>, Orientation> ORIENTATION =
            FACTORY.createEnumCssMetaData(
                Orientation.class,
                "-vfx-orientation",
                VFXList::orientationProperty,
                Orientation.VERTICAL
            );

        private static final CssMetaData<VFXList<?, ?>, Boolean> FIT_TO_VIEWPORT =
            FACTORY.createBooleanCssMetaData(
                "-vfx-fit-to-viewport",
                VFXList::fitToViewportProperty,
                true
            );

        private static final CssMetaData<VFXList<?, ?>, Number> CLIP_BORDER_RADIUS =
            FACTORY.createSizeCssMetaData(
                "-vfx-clip-border-radius",
                VFXList::clipBorderRadiusProperty,
                0.0
            );

        private static final CssMetaData<VFXList<?, ?>, Number> CACHE_CAPACITY =
            FACTORY.createSizeCssMetaData(
                "-vfx-cache-capacity",
                VFXList::cacheCapacityProperty,
                10
            );

        static {
            cssMetaDataList = StyleUtils.cssMetaDataList(
                MFXControl.getClassCssMetaData(),
                CELL_SIZE, SPACING, BUFFER_SIZE, ORIENTATION, FIT_TO_VIEWPORT, CLIP_BORDER_RADIUS, CACHE_CAPACITY
            );
        }
    }

    public static List<CssMetaData<? extends Styleable, ?>> getClassCssMetaData() {
        return StyleableProperties.cssMetaDataList;
    }

    @Override
    protected List<CssMetaData<? extends Styleable, ?>> getControlCssMetaData() {
        return getClassCssMetaData();
    }

    //================================================================================
    // Getters/Setters
    //================================================================================

    /// @return the cache instance used by this container
    protected VFXCellsCache<T, C> getCache() {
        return cache;
    }

    /// Delegate for [VFXCellsCache#size()].
    public int cacheSize() {
        return cache.size();
    }

    @Override
    public ListProperty<T> itemsProperty() {
        return items;
    }

    @Override
    public CellFactory<T, C> getCellFactory() {
        return cellFactory;
    }

    /// @return the list's [VFXListManager], see [#createManager()]
    protected VFXListManager<T, C> getManager() {
        return manager;
    }

    public VFXListHelper<T, C> getHelper() {
        return helper.get();
    }

    /// Specifies the instance of the [VFXListHelper] built by the [#helperFactoryProperty()].
    public ReadOnlyObjectProperty<VFXListHelper<T, C>> helperProperty() {
        return helper.getReadOnlyProperty();
    }

    protected void setHelper(VFXListHelper<T, C> helper) {
        this.helper.set(helper);
    }

    public Function<Orientation, VFXListHelper<T, C>> getHelperFactory() {
        return helperFactory.get();
    }

    /// Specifies the function used to build a [VFXListHelper] instance depending on the container's orientation.
    public FunctionProperty<Orientation, VFXListHelper<T, C>> helperFactoryProperty() {
        return helperFactory;
    }

    public void setHelperFactory(Function<Orientation, VFXListHelper<T, C>> helperFactory) {
        this.helperFactory.set(helperFactory);
    }

    /// {@inheritDoc}
    ///
    /// In case the orientation is set to [Orientation#VERTICAL], this is to be considered a 'virtual' position,
    /// as the container will never reach unreasonably high values for performance reasons.
    /// See [VFXListHelper.VerticalHelper] to understand how virtual scroll is handled.
    @Override
    public DoubleProperty vPosProperty() {
        return vPos;
    }

    /// {@inheritDoc}
    ///
    /// In case the orientation is set to [Orientation#HORIZONTAL], this is to be considered a 'virtual' position,
    /// as the container will never reach unreasonably high values for performance reasons.
    /// See [VFXListHelper.HorizontalHelper] to understand how virtual scroll is handled.
    @Override
    public DoubleProperty hPosProperty() {
        return hPos;
    }

    public VFXListState<T, C> getState() {
        return state.get();
    }

    /// Specifies the container's current state. The state carries useful information such as the range of displayed items
    /// and the cells ordered by index, or by item (not ordered).
    public ReadOnlyObjectProperty<VFXListState<T, C>> stateProperty() {
        return state.getReadOnlyProperty();
    }

    protected void setState(VFXListState<T, C> state) {
        this.state.set(state);
    }

    public boolean isNeedsViewportLayout() {
        return needsViewportLayout.get();
    }

    /// Specifies whether the viewport needs to compute the layout of its content.
    ///
    /// Since this is read-only, layout requests must be sent by using [#requestViewportLayout()].
    public ReadOnlyBooleanProperty needsViewportLayoutProperty() {
        return needsViewportLayout.getReadOnlyProperty();
    }

    protected void setNeedsViewportLayout(boolean needsViewportLayout) {
        this.needsViewportLayout.set(needsViewportLayout);
    }

    @Override
    public VFXAutoScroller autoScroller() {
        return autoScroller;
    }

    @Override
    public VFXContext<T> context() {
        return context;
    }
}
