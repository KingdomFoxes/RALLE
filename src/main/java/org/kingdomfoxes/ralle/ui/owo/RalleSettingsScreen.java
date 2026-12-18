package org.kingdomfoxes.ralle.ui.owo;

import com.mojang.blaze3d.platform.InputConstants;
import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.DropdownComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.component.UIComponents;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.OverlayContainer;
import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.core.HorizontalAlignment;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.VerticalAlignment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.NotNull;
import org.kingdomfoxes.ralle.RalleClient;
import org.kingdomfoxes.ralle.api.settings.ActionEntry;
import org.kingdomfoxes.ralle.api.settings.BooleanSetting;
import org.kingdomfoxes.ralle.api.settings.ChoiceSetting;
import org.kingdomfoxes.ralle.api.settings.KeybindSetting;
import org.kingdomfoxes.ralle.api.settings.SettingsCategory;
import org.kingdomfoxes.ralle.api.settings.SettingsEntry;
import org.kingdomfoxes.ralle.api.settings.SettingsRegistry;
import org.kingdomfoxes.ralle.api.settings.SettingsSearch;
import org.kingdomfoxes.ralle.api.settings.SettingsSubcategory;
import org.kingdomfoxes.ralle.api.settings.CustomPanelEntry;
import org.kingdomfoxes.ralle.api.settings.CustomSettingsPanelRegistry;
import org.kingdomfoxes.ralle.chat.ChatLayoutService;
import org.kingdomfoxes.ralle.chat.rank.GuildRankService;
import org.kingdomfoxes.ralle.settings.RalleSettings;
import org.kingdomfoxes.ralle.cosmetics.NameplateDirectorySession;
import org.kingdomfoxes.ralle.cosmetics.CosmeticStyleSelection;
import org.kingdomfoxes.ralle.cosmetics.NameplateStyle;
import org.kingdomfoxes.ralle.sound.WheelsAbyssSoundInstance;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Locale;

public final class RalleSettingsScreen extends BaseOwoScreen<FlowLayout> {
    private static final int THEME_CONTROL_LANE_WIDTH = 160;
    private static final int THEME_BUTTON_WIDTH = 140;
    private final Screen parent;
    private final SettingsRegistry settings;
    private final ChatLayoutService chatLayout;
    private final SettingsNavigationState navigation;
    private final GuildRankService guildRanks;
    private final CustomSettingsPanelRegistry<OwoCustomSettingsPanelContext, UIComponent> customPanels;
    private final NameplateDirectorySession cosmetics;
    private final CosmeticStyleSelection cosmeticStyleSelection;
    private boolean savingNameplateColor;
    private boolean nameplateColorSaveFailed;
    private boolean foxAccessAvailable;
    private boolean classAutoOpenAvailable;
    private FlowLayout root;
    private FlowLayout sidebarNavigation;
    private FlowLayout document;
    private RalleScrollContainer scroll;
    private TextBoxComponent searchBox;
    private String selectedCategory;
    private String selectedSubcategory;
    private SettingsNavigationState.Page activePage;
    private String query = "";
    private SettingsNavigationState.Snapshot preSearchSnapshot;
    private KeybindSetting capturingKeybind;
    private java.util.function.Consumer<String> customKeyCapture;
    private java.util.function.Consumer<OwoUIGraphics> dragPreview;
    private WheelsAbyssSoundInstance wheelsAbyssSound;
    private float lastAppliedAbyssVolume = -1.0F;

    /** Draw a held settings row above the complete screen, outside nested list scissors. */
    void drawDragPreview(java.util.function.Consumer<OwoUIGraphics> preview) {
        dragPreview = preview;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        syncWheelsAbyssAudio();
        // Only a panel rendered this frame may contribute a preview.
        dragPreview = null;
        super.render(graphics, mouseX, mouseY, partialTick);
        var preview = dragPreview;
        dragPreview = null;
        if (preview != null) {
            graphics.nextStratum();
            preview.accept(OwoUIGraphics.of(graphics));
            graphics.nextStratum();
        }
    }

    /** Compact settings modals share the screen's keyboard capture without opening a new screen. */
    void captureOptionKey(java.util.function.Consumer<String> captured) {
        customKeyCapture = captured;
    }
    private ButtonComponent capturingButton;
    private double lastSavedScroll = -1;
    private SettingsScreenLayout.Geometry geometry;
    private Double pendingScrollProgress;

    RalleSettingsScreen(
            Screen parent,
            SettingsRegistry settings,
            ChatLayoutService chatLayout,
            SettingsNavigationState navigation,
            GuildRankService guildRanks,
            CustomSettingsPanelRegistry<OwoCustomSettingsPanelContext, UIComponent> customPanels,
            NameplateDirectorySession cosmetics,
            CosmeticStyleSelection cosmeticStyleSelection
    ) {
        this.parent = parent;
        this.settings = settings;
        this.foxAccessAvailable = settings.available(RalleSettings.RAID_LFG_ENABLED_ID);
        this.classAutoOpenAvailable = settings.available(RalleSettings.CLASS_SELECTOR_ID);
        this.chatLayout = chatLayout;
        this.navigation = navigation;
        this.guildRanks = guildRanks;
        this.customPanels = customPanels;
        this.cosmetics = cosmetics;
        this.cosmeticStyleSelection = cosmeticStyleSelection;
        var snapshot = navigation.snapshot();
        this.activePage = snapshot.page();
        this.selectedCategory = snapshot.categoryId();
        this.selectedSubcategory = snapshot.subcategoryId();
    }

    @Override
    protected @NotNull OwoUIAdapter<FlowLayout> createAdapter() {
        return OwoUIAdapter.create(this, UIContainers::verticalFlow);
    }

    @Override
    protected void build(FlowLayout root) {
        this.root = root;
        root.surface((context, component) -> {
                    io.wispforest.owo.ui.core.Surface.VANILLA_TRANSLUCENT.draw(context, component);
                    int fadeAlpha = WheelsAbyssState.fadeAlpha(wheelsAbyssProgress());
                    if (fadeAlpha > 0) {
                        context.fill(component.x(), component.y(),
                                component.x() + component.width(), component.y() + component.height(),
                                fadeAlpha << 24);
                    }
                })
                .horizontalAlignment(HorizontalAlignment.CENTER)
                .verticalAlignment(VerticalAlignment.CENTER);

        geometry = SettingsScreenLayout.calculate(width, height);
        var panel = UIContainers.verticalFlow(Sizing.fixed(geometry.panelWidth()), Sizing.fixed(geometry.panelHeight()));
        panel.gap(SettingsScreenLayout.PANEL_GAP)
                .padding(Insets.of(SettingsScreenLayout.PANEL_PADDING))
                .surface(RalleSurfaces.FRAMED_NAVY);
        panel.child(RalleHeader.create(Component.literal("RALLE SETTINGS")));

        var body = UIContainers.horizontalFlow(Sizing.fixed(geometry.bodyWidth()), Sizing.fixed(geometry.bodyHeight()));
        body.gap(SettingsScreenLayout.PANEL_GAP);

        var sidebar = UIContainers.verticalFlow(Sizing.fixed(geometry.sidebarWidth()), Sizing.fixed(geometry.bodyHeight()));
        sidebar.gap(SettingsScreenLayout.SIDEBAR_GAP)
                .padding(Insets.of(SettingsScreenLayout.SIDEBAR_PADDING))
                .surface(RalleSurfaces.NAVY_PANEL);
        searchBox = UIComponents.textBox(Sizing.fill(100));
        searchBox.verticalSizing(Sizing.fixed(SettingsScreenLayout.SEARCH_HEIGHT));
        searchBox.setHint(RalleTheme.ui(Component.translatable("ralle.settings.search")));
        searchBox.onChanged().subscribe(this::searchChanged);
        sidebar.child(searchBox);
        sidebarNavigation = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
        sidebarNavigation.gap(0);
        var sidebarScroll = new RalleScrollContainer(
                Sizing.fill(100), Sizing.fixed(geometry.navigationHeight()), sidebarNavigation
        );
        sidebarScroll.scrollbarThiccness(2).scrollStep(18);
        sidebar.child(sidebarScroll);

        document = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
        document.gap(8).padding(Insets.of(SettingsScreenLayout.DOCUMENT_PADDING));
        scroll = new RalleScrollContainer(
                Sizing.fixed(geometry.documentWidth()), Sizing.fixed(geometry.bodyHeight()), document
        );
        scroll.wheelStep(24).scrollbarThiccness(4).surface(RalleSurfaces.NAVY_PANEL);
        var supporterPane = new SupporterSettingsPane(
                Sizing.fixed(geometry.documentWidth()), Sizing.fixed(geometry.bodyHeight()), scroll, scroll,
                () -> query.isEmpty() && "cosmetics".equals(selectedCategory) && supporterSettingsLocked());
        body.child(sidebar).child(supporterPane);
        panel.child(body);
        root.child(panel);

        rebuildSidebar();
        var snapshot = navigation.snapshot();
        renderSnapshot(snapshot);
        syncWheelsAbyssAudio();
    }

    private void rebuildSidebar() {
        sidebarNavigation.clearChildren();
        var entries = new ArrayList<NavigationEntry>();
        entries.add(new NavigationEntry(
                Component.translatable("ralle.settings.about"),
                selectedCategory == null && query.isEmpty(),
                false,
                ignored -> selectAbout()
        ));
        for (var category : navigableCategories()) {
            boolean expanded = category.id().equals(selectedCategory);
            boolean selected = expanded && activePage == SettingsNavigationState.Page.CATEGORY;
            entries.add(new NavigationEntry(
                    category.title(), selected && query.isEmpty(), false, ignored -> selectCategory(category)
            ));
            if (!expanded || !query.isEmpty()) continue;
            for (var subcategory : category.subcategories()) {
                entries.add(new NavigationEntry(
                        subcategory.title(),
                        activePage == SettingsNavigationState.Page.SUBCATEGORY
                                && subcategory.id().equals(selectedSubcategory),
                        true,
                        ignored -> selectSubcategory(category, subcategory)
                ));
            }
        }
        var shapes = SettingsNavigationRailGeometry.shapes(entries.stream()
                .map(entry -> entry.subcategory()
                        ? SettingsNavigationRailGeometry.Level.SUBCATEGORY
                        : SettingsNavigationRailGeometry.Level.CATEGORY)
                .toList());
        for (int index = 0; index < entries.size(); index++) {
            sidebarNavigation.child(navigationRow(entries.get(index), shapes.get(index), index + 1 < entries.size()));
        }
    }

    private UIComponent navigationRow(
            NavigationEntry entry,
            SettingsNavigationRailGeometry.Shape shape,
            boolean gapAfter
    ) {
        int visualHeight = entry.subcategory() ? 18 : 20;
        int rowHeight = visualHeight + (gapAfter ? SettingsScreenLayout.NAVIGATION_ROW_GAP : 0);
        int color = entry.selected() ? RalleTheme.accentArgb() : entry.subcategory()
                ? org.kingdomfoxes.ralle.ui.theme.RallePalette.secondary()
                : org.kingdomfoxes.ralle.ui.theme.RallePalette.primaryText();
        var row = new SettingsNavigationRailComponent(
                Sizing.fill(100), Sizing.fixed(rowHeight), shape, visualHeight
        );
        int buttonLeftMargin = entry.subcategory() ? 8 : 0;
        var button = new NavigationButtonComponent(
                RalleTheme.ui(entry.label()).copy().withColor(color), entry.subcategory(), ignored -> {}
        );
        button.sizing(Sizing.fill(100), Sizing.fixed(visualHeight));
        button.margins(Insets.left(buttonLeftMargin));
        button.textShadow(false).renderer(RalleButtonRenderers.navigation(
                SettingsNavigationRailGeometry.highlightLeftInset(
                        entry.subcategory()
                                ? SettingsNavigationRailGeometry.Level.SUBCATEGORY
                                : SettingsNavigationRailGeometry.Level.CATEGORY,
                        buttonLeftMargin
                )
        ));
        button.onPress(entry.pressed());
        row.child(button);
        return row;
    }

    private record NavigationEntry(
            Component label,
            boolean selected,
            boolean subcategory,
            java.util.function.Consumer<ButtonComponent> pressed
    ) {}

    private void selectAbout() {
        if (!query.isEmpty()) searchBox.text("");
        query = "";
        activePage = SettingsNavigationState.Page.ABOUT;
        selectedCategory = null;
        selectedSubcategory = null;
        navigation.showAbout();
        rebuildSidebar();
        renderAbout();
    }

    private void selectCategory(SettingsCategory category) {
        if (!query.isEmpty()) searchBox.text("");
        activePage = SettingsNavigationState.Page.CATEGORY;
        selectedCategory = category.id();
        selectedSubcategory = null;
        navigation.showCategory(selectedCategory, 0);
        rebuildSidebar();
        renderCategoryPage(category, 0);
    }

    private void selectSubcategory(SettingsCategory category, SettingsSubcategory subcategory) {
        if (!query.isEmpty()) searchBox.text("");
        activePage = SettingsNavigationState.Page.SUBCATEGORY;
        selectedCategory = category.id();
        selectedSubcategory = subcategory.id();
        navigation.showSubcategory(selectedCategory, selectedSubcategory, 0);
        rebuildSidebar();
        renderSubcategoryPage(category, subcategory, 0);
    }

    private void renderAbout() {
        stopWheelsAbyssAudio();
        pendingScrollProgress = null;
        document.clearChildren();
        scroll.scrollToImmediately(0);
        int textWidth = documentTextWidth();
        var version = FabricLoader.getInstance().getModContainer("ralle")
                .map(container -> container.getMetadata().getVersion().getFriendlyString()).orElse("development");
        var identity = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
        identity.verticalAlignment(VerticalAlignment.CENTER);
        identity.child(UIComponents.label(RalleTheme.ui(Component.literal("R.A.L.L.E.")))
                .lineHeight(RalleTheme.BODY_LINE_HEIGHT).color(RalleTheme.accent()).shadow(false));
        identity.child(UIComponents.label(RalleTheme.ui(Component.literal("Version " + version)))
                .lineHeight(RalleTheme.BODY_LINE_HEIGHT).color(RalleTheme.muted()).margins(Insets.left(6)));
        document.child(identity);
        document.child(UIComponents.label(RalleTheme.ui(Component.translatable("ralle.settings.about.description")))
                .lineHeight(RalleTheme.BODY_LINE_HEIGHT).color(RalleTheme.text()).maxWidth(textWidth));
        var links = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
        links.gap(6);
        var source = UIComponents.button(RalleTheme.ui(Component.translatable("ralle.settings.about.source")), ignored ->
                ConfirmLinkScreen.confirmLinkNow(this, "https://github.com/KingdomFoxes/RALLE"));
        var issues = UIComponents.button(RalleTheme.ui(Component.translatable("ralle.settings.about.issues")), ignored ->
                ConfirmLinkScreen.confirmLinkNow(this, "https://github.com/KingdomFoxes/RALLE/issues"));
        var support = UIComponents.button(RalleTheme.ui(Component.translatable("ralle.settings.about.support")), ignored ->
                ConfirmLinkScreen.confirmLinkNow(this, "https://ko-fi.com/kingdomfoxes"));
        var website = UIComponents.button(RalleTheme.ui(Component.translatable("ralle.settings.about.website")), ignored ->
                ConfirmLinkScreen.confirmLinkNow(this, "https://kingdomfoxes.com/"));
        var row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
        row.gap(6);
        int rowWidth = 0;
        for (var button : java.util.List.of(source, issues, support, website)) {
            int buttonWidth = Math.min(textWidth, button == source ? 52 : 110);
            if (rowWidth > 0 && rowWidth + 6 + buttonWidth > textWidth) {
                links.child(row);
                row = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
                row.gap(6);
                rowWidth = 0;
            }
            button.sizing(Sizing.fixed(buttonWidth), Sizing.fixed(20));
            button.renderer(RalleButtonRenderers.neutral());
            row.child(button);
            rowWidth += (rowWidth == 0 ? 0 : 6) + buttonWidth;
        }
        links.child(row);
        document.child(links);
        var about = settings.categories().stream().filter(category -> "about".equals(category.id())).findFirst().orElseThrow();
        for (var entry : about.entries()) document.child(entryRow(entry));
        document.child(fixedSpacer(SettingsScreenLayout.MINIMUM_DOCUMENT_BOTTOM_SPACE));
    }

    private void renderCategoryPage(SettingsCategory category, double progress) {
        activePage = SettingsNavigationState.Page.CATEGORY;
        selectedCategory = category.id();
        selectedSubcategory = null;
        renderEntryPage(category.title(), category.entries(), progress);
    }

    private void renderSubcategoryPage(SettingsCategory category, SettingsSubcategory subcategory, double progress) {
        activePage = SettingsNavigationState.Page.SUBCATEGORY;
        selectedCategory = category.id();
        selectedSubcategory = subcategory.id();
        renderEntryPage(subcategory.title(), subcategory.entries(), progress);
    }

    private void renderEntryPage(Component title, java.util.List<SettingsEntry> entries, double progress) {
        document.clearChildren();
        document.child(new SettingsSectionDivider(title));
        boolean wheelsPage = activePage == SettingsNavigationState.Page.CATEGORY && "wheels".equals(selectedCategory);
        if (wheelsPage) {
            int side = Math.min(192, documentTextWidth());
            var imageRow = UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
            imageRow.horizontalAlignment(HorizontalAlignment.CENTER);
            imageRow.child(UIComponents.texture(
                    Identifier.fromNamespaceAndPath("ralle", "textures/gui/wheel/settings_wheel.png"),
                    0, 0, 64, 64, 64, 64).sizing(Sizing.fixed(side), Sizing.fixed(side)));
            document.child(imageRow);
        }
        var visible = SettingsPageContent.visibleEntries(settings, entries);
        if (visible.isEmpty() && !entries.isEmpty()) {
            var unmet = SettingsPageContent.unmetParentTitles(settings, entries);
            document.child(UIComponents.label(RalleTheme.ui(Component.translatable(
                            "ralle.settings.page.requires", String.join(", ", unmet))))
                    .lineHeight(RalleTheme.BODY_LINE_HEIGHT).color(RalleTheme.accent()).maxWidth(documentTextWidth()));
        } else {
            for (var entry : visible) document.child(entryRow(entry));
        }
        if (wheelsPage && wheelsAbyssEnabled()) {
            document.child(fixedSpacer(WheelsAbyssState.VOID_HEIGHT));
            document.child(new WheelsAbyssFooterComponent(this::triggerWheelsEye));
            scroll.scrollToImmediately(0);
            pendingScrollProgress = 0.0;
        } else {
            document.child(fixedSpacer(SettingsScreenLayout.MINIMUM_DOCUMENT_BOTTOM_SPACE));
            pendingScrollProgress = Math.clamp(progress, 0, 1);
        }
        syncWheelsAbyssAudio();
    }

    private void renderSnapshot(SettingsNavigationState.Snapshot snapshot) {
        if (snapshot.about()) {
            activePage = SettingsNavigationState.Page.ABOUT;
            selectedCategory = null;
            selectedSubcategory = null;
            renderAbout();
            return;
        }
        var category = category(snapshot.categoryId());
        if (category == null) {
            selectAbout();
            return;
        }
        if (snapshot.categoryPage()) {
            renderCategoryPage(category, snapshot.scrollProgress());
            return;
        }
        var subcategory = category.subcategories().stream()
                .filter(candidate -> candidate.id().equals(snapshot.subcategoryId())).findFirst().orElse(null);
        if (subcategory == null) renderCategoryPage(category, 0);
        else renderSubcategoryPage(category, subcategory, snapshot.scrollProgress());
    }

    OverlayContainer<UIComponent> showModal(UIComponent content) {
        var overlay = new RalleModalOverlay<>(content);
        root.child(overlay);
        return overlay;
    }

    private FlowLayout entryRow(SettingsEntry entry) {
        if (entry instanceof CustomPanelEntry panel) {
            var wrapper = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
            wrapper.child(customPanels.render(panel.providerId(),
                    new OwoCustomSettingsPanelContext(this, documentTextWidth())));
            return wrapper;
        }
        boolean available = settings.available(entry.id());
        boolean themeChoice = RalleSettings.UI_THEME_ID.equals(entry.id());
        int themeCopyWidth = geometry.documentWidth() - SettingsScreenLayout.DOCUMENT_PADDING * 2
                - 10 - 4 - THEME_CONTROL_LANE_WIDTH;
        boolean stacked = width < 540 || (themeChoice && themeCopyWidth < 180);
        var row = stacked
                ? UIContainers.verticalFlow(Sizing.fill(100), Sizing.content())
                : UIContainers.horizontalFlow(Sizing.fill(100), Sizing.content());
        row.gap(4).padding(Insets.of(5)).surface(RalleSurfaces.NAVY_ROW);
        if (!stacked) row.verticalAlignment(VerticalAlignment.CENTER);

        var copy = UIContainers.verticalFlow(stacked ? Sizing.fill(100)
                : themeChoice ? Sizing.fixed(themeCopyWidth) : Sizing.fill(67), Sizing.content());
        copy.gap(2);
        var titleLabel = UIComponents.label(titleForDisplay(entry)).lineHeight(RalleTheme.BODY_LINE_HEIGHT)
                .color(available ? RalleTheme.text() : RalleTheme.DISABLED);
        if (RalleSettings.FOX_EXCLUSIVE_IDS.contains(entry.id()))
            titleLabel.maxWidth(SettingsScreenLayout.descriptionWidth(geometry.documentWidth(), stacked));
        copy.child(titleLabel);
        copy.child(UIComponents.label(descriptionForDisplay(entry, available)).lineHeight(RalleTheme.BODY_LINE_HEIGHT)
                .color(available ? RalleTheme.muted() : RalleTheme.DISABLED)
                .maxWidth(themeChoice && !stacked ? themeCopyWidth
                        : SettingsScreenLayout.descriptionWidth(geometry.documentWidth(), stacked)));
        if (!available && !RalleSettings.FOX_EXCLUSIVE_IDS.contains(entry.id())) {
            var reason = settings.unavailableReason(entry.id()).orElseGet(() -> {
                var unmet = settings.unmetDependencies(entry.id()).stream()
                        .map(setting -> setting.title().getString()).toList();
                return Component.translatable("ralle.settings.requires", String.join(", ", unmet));
            });
            copy.child(UIComponents.label(RalleTheme.ui(reason))
                    .lineHeight(RalleTheme.BODY_LINE_HEIGHT)
                    .color(RalleTheme.accent())
                    .maxWidth(SettingsScreenLayout.dependencyDescriptionWidth(geometry.documentWidth())));
        }
        row.child(copy);
        row.child(control(entry, controlAvailable(entry.id())));
        return row;
    }

    static Component titleForDisplay(SettingsEntry entry) {
        var title = entry.title().copy();
        if (RalleSettings.FOX_EXCLUSIVE_IDS.contains(entry.id())) {
            title.append(Component.literal(" ").append(
                    Component.translatable("ralle.settings.fox-exclusive").withColor(RalleTheme.accentRgb())));
        }
        return RalleTheme.ui(title);
    }

    private Component descriptionForDisplay(SettingsEntry entry, boolean available) {
        if (available && "text-shadow".equals(entry.id())) {
            return RalleTheme.ui(Component.translatable(
                    "ralle.settings.option.text-shadow.description",
                    Component.translatable("ralle.settings.option.text-shadow.description.note")
                            .withColor(RalleTheme.accentRgb())
            ));
        }
        if (RalleSettings.MATERIAL_RESOLUTION_ID.equals(entry.id())) {
            return RalleTheme.ui(Component.translatable(
                    "ralle.settings.option.material-resolution.description",
                    Component.translatable("ralle.settings.option.material-resolution.description.note")
                            .withColor(RalleTheme.accentRgb())));
        }
        return RalleTheme.ui(entry.description());
    }

    private UIComponent control(SettingsEntry entry, boolean available) {
        if (entry instanceof org.kingdomfoxes.ralle.api.settings.TextSetting setting) {
            var input = UIComponents.textBox(Sizing.fixed(126));
            input.id("setting-control-" + entry.id());
            input.verticalSizing(Sizing.fixed(20));
            input.setMaxLength(setting.maxLength());
            input.setMessage(RalleTheme.ui(entry.title()));
            input.text(setting.value());
            if (RalleSettings.POINT_AND_LAUGH_ID.equals(setting.id())) {
                input.setHint(RalleTheme.ui(Component.translatable("ralle.settings.option.point-and-laugh.placeholder")
                        .withStyle(ChatFormatting.GRAY)));
            }
            input.active = available;
            input.onChanged().subscribe(setting::set);
            return input;
        }
        if (entry instanceof BooleanSetting setting) {
            var toggle = new RalleToggleComponent(setting, pressed -> toggleBoolean(setting, pressed));
            configureToggle(entry, available, toggle);
            if (RalleSettings.INTERNAL_GUILD_RANKS_ID.equals(setting.id())) {
                var refresh = UIComponents.button(Component.empty(), ignored -> guildRanks.requestRefresh());
                refresh.id("guild-ranks-refresh");
                refresh.sizing(Sizing.fixed(20), Sizing.fixed(20));
                refresh.renderer(RalleButtonRenderers.refresh());
                updateGuildRankRefreshButton(refresh);

                var refreshLane = UIContainers.horizontalFlow(Sizing.fixed(40), Sizing.fixed(20));
                refreshLane.horizontalAlignment(HorizontalAlignment.RIGHT);
                refreshLane.child(refresh);

                var toggleLane = UIContainers.horizontalFlow(Sizing.fixed(83), Sizing.fixed(20));
                toggleLane.child(toggle);
                var controls = UIContainers.horizontalFlow(Sizing.fixed(RalleTogglePresentation.CONTROL_LANE_WIDTH), Sizing.fixed(20));
                controls.gap(3).child(refreshLane).child(toggleLane);
                return controls;
            }
            var toggleLane = UIContainers.horizontalFlow(
                    Sizing.fixed(RalleTogglePresentation.CONTROL_LANE_WIDTH),
                    Sizing.fixed(RalleTogglePresentation.CONTROL_HEIGHT)
            );
            toggleLane.horizontalAlignment(HorizontalAlignment.CENTER);
            toggleLane.child(toggle);
            return toggleLane;
        }

        ButtonComponent button;
        if (entry instanceof org.kingdomfoxes.ralle.api.settings.ColorSetting setting) {
            button = RalleIconButtons.labeledPalette(Component.translatable("ralle.settings.color.edit"),
                    ignored -> ConsumableColorDialogScreen.openQueueColor(this, setting));
            configureControlButton(entry, available, button);
            button.horizontalSizing(Sizing.fixed(126));
            var lane = UIContainers.horizontalFlow(Sizing.fixed(126), Sizing.fixed(20));
            lane.horizontalAlignment(HorizontalAlignment.CENTER);
            lane.child(button);
            return lane;
        } else if (entry instanceof ChoiceSetting setting) {
            button = UIComponents.button(choiceLabel(setting), ignored -> openChoice(setting, buttonFor(entry.id())));
            button.renderer(RalleButtonRenderers.neutral());
        } else if (entry instanceof ActionEntry action) {
            button = UIComponents.button(RalleSettings.NAMEPLATE_COLOR_ID.equals(action.id()) ? nameplateColorLabel() : RalleTheme.ui(Component.translatable("ralle.settings.action.open")), ignored -> openAction(action));
            button.renderer(RalleButtonRenderers.neutral());
        } else if (entry instanceof KeybindSetting setting) {
            button = UIComponents.button(keybindLabel(setting), ignored -> beginKeyCapture(setting, buttonFor(entry.id())));
            button.renderer(RalleButtonRenderers.neutral());
            if (!KeybindSetting.UNBOUND.equals(setting.value())) {
                configureControlButton(entry, available, button);
                button.horizontalSizing(Sizing.fixed(102));
                var reset = UIComponents.button(
                        Component.empty(),
                        ignored -> resetKeybind(setting, button)
                );
                reset.sizing(Sizing.fixed(20), Sizing.fixed(20));
                reset.renderer(RalleButtonRenderers.destructiveX());
                reset.active = available;
                reset.tooltip(RalleTheme.ui(Component.translatable(
                        available ? "ralle.settings.keybind.reset" : "ralle.settings.unavailable")));

                var controls = UIContainers.horizontalFlow(Sizing.fixed(126), Sizing.fixed(20));
                controls.gap(4).child(reset).child(button);
                return controls;
            }
        } else {
            throw new IllegalArgumentException("Unknown settings entry type: " + entry.getClass().getName());
        }
        configureControlButton(entry, available, button);
        if (RalleSettings.UI_THEME_ID.equals(entry.id())) {
            var lane = UIContainers.horizontalFlow(Sizing.fixed(THEME_CONTROL_LANE_WIDTH), Sizing.fixed(20));
            lane.horizontalAlignment(HorizontalAlignment.CENTER);
            lane.child(button);
            return lane;
        }
        return button;
    }

    private void configureToggle(SettingsEntry entry, boolean available, RalleToggleComponent toggle) {
        toggle.id("setting-control-" + entry.id());
        toggle.sizing(Sizing.fixed(RalleTogglePresentation.TRACK_WIDTH), Sizing.fixed(RalleTogglePresentation.CONTROL_HEIGHT));
        toggle.active = available;
    }

    private void configureControlButton(SettingsEntry entry, boolean available, ButtonComponent button) {
        button.id("setting-control-" + entry.id());
        int controlWidth = RalleSettings.UI_THEME_ID.equals(entry.id()) ? THEME_BUTTON_WIDTH : 126;
        button.sizing(Sizing.fixed(controlWidth), Sizing.fixed(20));
        button.active = available;
        if (!available) button.tooltip(RalleTheme.ui(
                RalleSettings.NAMEPLATE_COLOR_ID.equals(entry.id()) || RalleSettings.MATERIAL_RESOLUTION_ID.equals(entry.id())
                        ? Component.translatable("ralle.cosmetics.supporter.locked")
                        : settings.unavailableReason(entry.id())
                                .orElseGet(() -> Component.translatable("ralle.settings.unavailable"))));
    }

    private void toggleBoolean(BooleanSetting setting, ButtonComponent trigger) {
        if (!controlAvailable(setting.id())) return;
        int triggerViewportOffset = trigger.y() - scroll.y();
        double fallbackProgress = scroll.progress();
        setting.set(!setting.value());
        if (query.isEmpty()) rebuildCurrentPage(fallbackProgress);
        else renderSearchResults();
        var replacement = buttonFor(setting.id());
        if (replacement == null) return;

        int replacementDocumentOffset = replacement.y() - document.y();
        scroll.scrollToOffsetImmediately(SettingsScreenLayout.anchoredScrollOffset(
                replacementDocumentOffset, triggerViewportOffset, scroll.maximumOffset()
        ));
        pendingScrollProgress = null;
    }

    private ButtonComponent buttonFor(String id) {
        return root.childById(ButtonComponent.class, "setting-control-" + id);
    }

    private void openChoice(ChoiceSetting setting, ButtonComponent trigger) {
        if (trigger == null || !controlAvailable(setting.id())) return;
        DropdownComponent.openContextMenu(this, root, FlowLayout::child,
                trigger.x(), trigger.y() + trigger.height(), menu -> {
                    for (var choice : setting.choices()) {
                        if (RalleSettings.MATERIAL_RESOLUTION_ID.equals(setting.id()) && "recipe".equals(choice)) continue;
                        menu.button(RalleTheme.ui(choiceLabel(setting, choice)), dropdown -> {
                            if (!controlAvailable(setting.id())) {
                                root.removeChild(dropdown);
                                return;
                            }
                            double progress = scroll.progress();
                            setting.set(choice);
                            root.removeChild(dropdown);
                            if (RalleSettings.INTERFACE_FONT_ID.equals(setting.id())
                                    || RalleSettings.UI_THEME_ID.equals(setting.id())) {
                                refreshSearchHintTypography();
                                rebuildSidebar();
                                if (!query.isEmpty()) renderSearchResults();
                                else rebuildCurrentPage(progress);
                            } else {
                                trigger.setMessage(choiceLabel(setting));
                            }
                        });
                    }
                });
    }

    private void beginKeyCapture(KeybindSetting setting, ButtonComponent button) {
        capturingKeybind = setting;
        capturingButton = button;
        if (button != null) button.setMessage(RalleTheme.ui(Component.translatable("ralle.settings.keybind.press-key")));
    }

    private void resetKeybind(KeybindSetting setting, ButtonComponent trigger) {
        updateKeybind(setting, KeybindSetting.UNBOUND, trigger);
    }

    private void updateKeybind(KeybindSetting setting, String value, ButtonComponent trigger) {
        int triggerViewportOffset = trigger.y() - scroll.y();
        double fallbackProgress = scroll.progress();
        setting.set(value);
        if (query.isEmpty()) {
            rebuildCurrentPage(fallbackProgress);
        } else {
            renderSearchResults();
        }

        var replacement = buttonFor(setting.id());
        if (replacement == null) return;
        int replacementDocumentOffset = replacement.y() - document.y();
        scroll.scrollToOffsetImmediately(SettingsScreenLayout.anchoredScrollOffset(
                replacementDocumentOffset, triggerViewportOffset, scroll.maximumOffset()
        ));
        pendingScrollProgress = null;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE && RalleModalDialogs.dismissTop(root)) {
            customKeyCapture = null;
            capturingKeybind = null;
            capturingButton = null;
            return true;
        }
        if (customKeyCapture != null) {
            var captured = customKeyCapture;
            customKeyCapture = null;
            var key = event.key() == GLFW.GLFW_KEY_BACKSPACE || event.key() == GLFW.GLFW_KEY_DELETE
                    ? InputConstants.UNKNOWN : InputConstants.getKey(event);
            captured.accept(key == InputConstants.UNKNOWN ? KeybindSetting.UNBOUND : key.getName());
            return true;
        }
        if (capturingKeybind != null) {
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
                var cancelled = capturingKeybind;
                capturingKeybind = null;
                if (capturingButton != null) capturingButton.setMessage(keybindLabel(cancelled));
                capturingButton = null;
                return true;
            }
            var key = event.key() == GLFW.GLFW_KEY_BACKSPACE || event.key() == GLFW.GLFW_KEY_DELETE
                    ? InputConstants.UNKNOWN : InputConstants.getKey(event);
            var captured = capturingKeybind;
            var trigger = capturingButton;
            capturingKeybind = null;
            capturingButton = null;
            updateKeybind(captured, key == InputConstants.UNKNOWN ? KeybindSetting.UNBOUND : key.getName(), trigger);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (customKeyCapture != null) return true;
        if (capturingKeybind != null) {
            // Raid LFG bindings are deliberately keyboard-only; keep waiting for a keyboard key.
            return true;
        }
        return super.mouseClicked(event, doubled);
    }

    private void openAction(ActionEntry action) {
        persistNavigation();
        if ("edit-chat-layout".equals(action.id())) {
            minecraft.setScreen(new ChatLayoutEditorScreen(this, chatLayout));
        } else if ("edit-notification-position".equals(action.id())) {
            minecraft.setScreen(new ChatLayoutEditorScreen(this, chatLayout, LfgNotificationOverlay.ELEMENT_ID));
        } else if ("edit-huds".equals(action.id())) {
            minecraft.setScreen(ChatLayoutEditorScreen.forAllEnabled(this, chatLayout, settings));
        } else if (RalleSettings.NAMEPLATE_COLOR_ID.equals(action.id())) {
            openNameplateColors();
        } else {
            throw new IllegalArgumentException("Unknown settings action: " + action.id());
        }
    }

    private Component nameplateColorLabel() {
        if (!savingNameplateColor && nameplateColorSaveFailed) return RalleTheme.dropdownLabel(Component.translatable("ralle.cosmetics.color.failed.short"));
        if (savingNameplateColor) return RalleTheme.ui(Component.translatable("ralle.cosmetics.color.saving"));
        var identity = cosmetics.cached(minecraft.getUser().getProfileId());
        if (identity != null && identity.missingStyle())
            return RalleTheme.dropdownLabel(Component.translatable("ralle.cosmetics.color.missing"));
        return RalleTheme.dropdownLabel(identity != null && identity.selectedStyle() != null
                ? Component.literal(identity.selectedStyle().label())
                : Component.translatable("ralle.cosmetics.color.none"));
    }

    private void openNameplateColors() {
        var trigger = buttonFor(RalleSettings.NAMEPLATE_COLOR_ID);
        if (trigger == null || savingNameplateColor || supporterSettingsLocked()) return;
        var identity = cosmetics.cached(minecraft.getUser().getProfileId());
        DropdownComponent.openContextMenu(this, root, FlowLayout::child,
                trigger.x(), trigger.y() + trigger.height(), menu -> {
                    if (identity == null) {
                        menu.text(RalleTheme.ui(Component.translatable("ralle.cosmetics.color.unavailable")));
                        return;
                    }
                    var available = NameplateStyle.available(identity.grants());
                    if (available.isEmpty()) {
                        menu.text(RalleTheme.ui(Component.translatable("ralle.cosmetics.color.no_styles")));
                        return;
                    }
                    menu.button(RalleTheme.ui(Component.translatable("ralle.cosmetics.color.none")), dropdown -> {
                        root.removeChild(dropdown);
                        selectNameplateColor(null);
                    });
                    for (var style : available) {
                        menu.button(RalleTheme.ui(Component.literal(style.label())), dropdown -> {
                            root.removeChild(dropdown);
                            selectNameplateColor(style.id());
                        });
                    }
                });
    }

    private void selectNameplateColor(String styleId) {
        var trigger = buttonFor(RalleSettings.NAMEPLATE_COLOR_ID);
        var identity = cosmetics.cached(minecraft.getUser().getProfileId());
        if (trigger == null || savingNameplateColor || supporterSettingsLocked() || identity == null
                || java.util.Objects.equals(styleId, identity.selectedStyleId())) return;
        savingNameplateColor = true;
        nameplateColorSaveFailed = false;
        trigger.active = false;
        // The Component overload splits text and rejects null before select() is reached.
        trigger.tooltip(java.util.List.<net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent>of());
        trigger.setMessage(nameplateColorLabel());
        cosmeticStyleSelection.select(styleId).whenComplete((accepted, failure) ->
                minecraft.execute(() -> {
                    savingNameplateColor = false;
                    nameplateColorSaveFailed = failure != null;
                    if (minecraft.screen != this) return;
                    var current = buttonFor(RalleSettings.NAMEPLATE_COLOR_ID);
                    if (current == null) return;
                    current.active = controlAvailable(RalleSettings.NAMEPLATE_COLOR_ID);
                    current.setMessage(nameplateColorLabel());
                    if (failure != null) current.tooltip(RalleTheme.ui(
                            Component.translatable("ralle.cosmetics.color.failed")));
                }));
    }

    private void searchChanged(String rawQuery) {
        var next = rawQuery.strip().toLowerCase(Locale.ROOT);
        if (query.isEmpty() && !next.isEmpty()) {
            persistNavigation();
            preSearchSnapshot = navigation.snapshot();
        }
        query = next;
        if (query.isEmpty()) {
            var restore = preSearchSnapshot == null ? navigation.snapshot() : preSearchSnapshot;
            preSearchSnapshot = null;
            renderSnapshot(restore);
            rebuildSidebar();
            return;
        }
        renderSearchResults();
        rebuildSidebar();
    }

    private void renderSearchResults() {
        stopWheelsAbyssAudio();
        pendingScrollProgress = null;
        document.clearChildren();
        scroll.scrollToImmediately(0);
        int matches = 0;
        for (var result : SettingsSearch.find(settings, query)) {
                var category = result.category();
                var matchingEntries = result.entries();
                var group = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
                group.gap(5).padding(Insets.of(7)).surface(RalleSurfaces.NAVY_PANEL);
                var breadcrumb = result.categoryPage()
                        ? category.title()
                        : Component.empty().append(category.title()).append(" › ").append(result.subcategory().title());
                var openPage = UIComponents.button(RalleTheme.ui(breadcrumb), ignored -> openSearchResult(result));
                openPage.sizing(Sizing.fill(100), Sizing.fixed(20));
                openPage.renderer(RalleButtonRenderers.navigation(0));
                group.child(openPage);
                if ("cosmetics".equals(category.id())) {
                    var content = UIContainers.verticalFlow(Sizing.fill(100), Sizing.content());
                    content.gap(5);
                    for (var entry : matchingEntries) content.child(entryRow(entry));
                    group.child(new SupporterSettingsPane(Sizing.fill(100), Sizing.content(), content,
                            scroll, this::supporterSettingsLocked));
                } else {
                    for (var entry : matchingEntries) group.child(entryRow(entry));
                }
                document.child(group);
                matches += matchingEntries.size();
        }
        if (matches == 0) {
            document.child(UIComponents.label(RalleTheme.ui(Component.translatable("ralle.settings.no-results", query)))
                    .lineHeight(RalleTheme.BODY_LINE_HEIGHT).color(RalleTheme.muted()).maxWidth(documentTextWidth()));
        }
        document.child(fixedSpacer(SettingsScreenLayout.MINIMUM_DOCUMENT_BOTTOM_SPACE));
    }

    private void openSearchResult(SettingsSearch.ResultGroup result) {
        if ("about".equals(result.category().id())) {
            selectAbout();
        } else if (result.categoryPage()) {
            selectCategory(result.category());
        } else {
            selectSubcategory(result.category(), result.subcategory());
        }
    }

    private void rebuildCurrentPage(double progress) {
        if (activePage == SettingsNavigationState.Page.ABOUT) {
            renderAbout();
            return;
        }
        var category = category(selectedCategory);
        if (category == null) {
            selectAbout();
        } else if (activePage == SettingsNavigationState.Page.CATEGORY) {
            renderCategoryPage(category, progress);
        } else {
            var subcategory = category.subcategories().stream()
                    .filter(candidate -> candidate.id().equals(selectedSubcategory)).findFirst().orElse(null);
            if (subcategory == null) selectAbout();
            else renderSubcategoryPage(category, subcategory, progress);
        }
    }

    @Override
    public void tick() {
        super.tick();
        boolean accessAvailable = settings.available(RalleSettings.RAID_LFG_ENABLED_ID);
        boolean autoOpenAvailable = settings.available(RalleSettings.CLASS_SELECTOR_ID);
        if (foxAccessAvailable != accessAvailable || classAutoOpenAvailable != autoOpenAvailable) {
            foxAccessAvailable = accessAvailable;
            classAutoOpenAvailable = autoOpenAvailable;
            double progress = scroll.progress();
            if (query.isEmpty()) rebuildCurrentPage(progress);
            else {
                renderSearchResults();
                pendingScrollProgress = progress;
            }
        }
        var colorControl = buttonFor(RalleSettings.NAMEPLATE_COLOR_ID);
        if (colorControl != null) {
            colorControl.setMessage(nameplateColorLabel());
            boolean wasActive = colorControl.active;
            colorControl.active = !savingNameplateColor && controlAvailable(RalleSettings.NAMEPLATE_COLOR_ID);
            if (colorControl.active && !wasActive && !nameplateColorSaveFailed)
                colorControl.tooltip(java.util.List.<net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent>of());
        }
        var resolutionControl = buttonFor(RalleSettings.MATERIAL_RESOLUTION_ID);
        if (resolutionControl != null) {
            boolean wasActive = resolutionControl.active;
            resolutionControl.active = controlAvailable(RalleSettings.MATERIAL_RESOLUTION_ID);
            if (resolutionControl.active && !wasActive)
                resolutionControl.tooltip(java.util.List.<net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent>of());
        }
        var rankRefresh = root.childById(ButtonComponent.class, "guild-ranks-refresh");
        var ownNameControl = buttonFor(RalleSettings.SHOW_OWN_NAMETAG_ID);
        if (ownNameControl != null) ownNameControl.active = controlAvailable(RalleSettings.SHOW_OWN_NAMETAG_ID);
        if (rankRefresh != null) updateGuildRankRefreshButton(rankRefresh);
        if (pendingScrollProgress != null) {
            scroll.scrollToImmediately(pendingScrollProgress);
            pendingScrollProgress = null;
        }
        syncWheelsAbyssAudio();
        if (query.isEmpty() && activePage != SettingsNavigationState.Page.ABOUT
                && Double.compare(scroll.progress(), lastSavedScroll) != 0) persistNavigation();
        navigation.flushIfIdle();
    }

    private boolean supporterSettingsLocked() {
        return !cosmetics.settingsAllowed();
    }

    private boolean controlAvailable(String id) {
        return settings.available(id) && (!(RalleSettings.NAMEPLATE_COLOR_ID.equals(id)
                || RalleSettings.MATERIAL_RESOLUTION_ID.equals(id)
                || RalleSettings.SHOW_OWN_NAMETAG_ID.equals(id)) || !supporterSettingsLocked());
    }

    private void updateGuildRankRefreshButton(ButtonComponent button) {
        button.active = guildRanks.canRefresh() && !guildRanks.refreshing();
        String tooltip = guildRanks.refreshing()
                ? "ralle.settings.guild-ranks.refreshing"
                : guildRanks.canRefresh()
                        ? "ralle.settings.guild-ranks.refresh"
                        : "ralle.settings.guild-ranks.refresh-unavailable";
        button.tooltip(RalleTheme.ui(Component.translatable(tooltip)));
    }

    private void persistNavigation() {
        if (!query.isEmpty() || activePage == SettingsNavigationState.Page.ABOUT || selectedCategory == null) return;
        lastSavedScroll = wheelsAbyssActive() ? 0
                : pendingScrollProgress != null ? pendingScrollProgress : scroll == null ? 0 : scroll.progress();
        if (activePage == SettingsNavigationState.Page.CATEGORY) {
            navigation.remember(SettingsNavigationState.Snapshot.categoryPage(selectedCategory, lastSavedScroll));
        } else {
            navigation.remember(SettingsNavigationState.Snapshot.subcategoryPage(selectedCategory, selectedSubcategory, lastSavedScroll));
        }
    }

    private boolean wheelsAbyssEnabled() {
        return RalleClient.initialized() && RalleClient.context().wheelsAbyssShutdown().enabled();
    }

    private boolean wheelsAbyssActive() {
        return wheelsAbyssEnabled()
                && query.isEmpty()
                && activePage == SettingsNavigationState.Page.CATEGORY
                && "wheels".equals(selectedCategory);
    }

    private double wheelsAbyssProgress() {
        if (!wheelsAbyssActive() || scroll == null) return 0.0;
        return scroll.visualProgress();
    }

    private void syncWheelsAbyssAudio() {
        if (minecraft == null) return;
        if (!wheelsAbyssActive()) {
            stopWheelsAbyssAudio();
            return;
        }
        var soundManager = minecraft.getSoundManager();
        if (wheelsAbyssSound == null || wheelsAbyssSound.isStopped()) {
            wheelsAbyssSound = new WheelsAbyssSoundInstance();
            lastAppliedAbyssVolume = -1.0F;
            soundManager.play(wheelsAbyssSound);
        }
        float targetVolume = WheelsAbyssState.audioVolume(wheelsAbyssProgress());
        if (Math.abs(targetVolume - lastAppliedAbyssVolume) > 0.001F) {
            wheelsAbyssSound.setScrollVolume(targetVolume);
            lastAppliedAbyssVolume = targetVolume;
            soundManager.refreshCategoryVolume(SoundSource.UI);
        }
    }

    private void stopWheelsAbyssAudio() {
        if (wheelsAbyssSound == null) return;
        var active = wheelsAbyssSound;
        wheelsAbyssSound = null;
        lastAppliedAbyssVolume = -1.0F;
        active.finish();
        if (minecraft != null) {
            minecraft.getSoundManager().stop(active);
        }
    }

    private void triggerWheelsEye() {
        stopWheelsAbyssAudio();
        if (RalleClient.initialized()) {
            RalleClient.context().wheelsAbyssShutdown().trigger(parent);
        }
    }

    private SettingsCategory category(String id) {
        return navigableCategories().stream().filter(category -> category.id().equals(id)).findFirst().orElse(null);
    }

    private java.util.List<SettingsCategory> navigableCategories() {
        return settings.categories().stream().filter(category -> !"about".equals(category.id())).toList();
    }

    private UIComponent fixedSpacer(int height) {
        var spacer = UIComponents.spacer();
        spacer.sizing(Sizing.fill(100), Sizing.fixed(height));
        return spacer;
    }

    private int documentTextWidth() {
        return Math.max(120, geometry.documentWidth() - 24);
    }

    private Component choiceLabel(ChoiceSetting setting) {
        if (RalleSettings.UI_THEME_ID.equals(setting.id())) {
            return RalleTheme.dropdownLabel(Component.translatable(
                    org.kingdomfoxes.ralle.ui.theme.RallePalette.labelKey(setting.value())));
        }
        return RalleTheme.dropdownLabel(choiceLabel(setting, setting.value()));
    }

    private Component choiceLabel(ChoiceSetting setting, String value) {
        if (RalleSettings.UI_THEME_ID.equals(setting.id())) {
            var theme = org.kingdomfoxes.ralle.ui.theme.RalleThemeCatalog.get(value);
            String label = Component.translatable(org.kingdomfoxes.ralle.ui.theme.RallePalette.labelKey(value)).getString();
            if (theme.contributor() != null) label += " (" + theme.contributor() + ")";
            return Component.literal(label);
        }
        return Component.translatable("ralle.settings.value." + value);
    }

    private void refreshSearchHintTypography() {
        searchBox.setHint(RalleTheme.ui(Component.translatable("ralle.settings.search")));
    }

    private Component keybindLabel(KeybindSetting setting) {
        if (KeybindSetting.UNBOUND.equals(setting.value())) {
            return RalleTheme.ui(Component.translatable("ralle.settings.keybind.unbound"));
        }
        try {
            if (RalleSettings.CLASS_MODIFIER_ID.equals(setting.id())
                    && org.kingdomfoxes.ralle.classes.ClassBindingConflicts.modifier(settings))
                return RalleTheme.ui(InputConstants.getKey(setting.value()).getDisplayName().copy()
                        .append(" · ").append(Component.translatable("ralle.classes.conflict"))
                        .withStyle(net.minecraft.ChatFormatting.RED));
            return RalleTheme.ui(InputConstants.getKey(setting.value()).getDisplayName());
        } catch (IllegalArgumentException ignored) {
            return RalleTheme.ui(Component.translatable("ralle.settings.keybind.unbound"));
        }
    }

    @Override
    public void removed() {
        stopWheelsAbyssAudio();
        customKeyCapture = null;
        persistNavigation();
        navigation.flush();
        super.removed();
    }

    @Override
    public void onClose() {
        if (RalleModalDialogs.dismissTop(root)) { customKeyCapture = null; return; }
        persistNavigation();
        minecraft.setScreen(parent);
    }
}
