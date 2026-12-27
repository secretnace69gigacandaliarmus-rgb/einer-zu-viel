package de.nacedev.einerzuviel.client;

import de.nacedev.einerzuviel.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleFunction;
import java.util.stream.Stream;

/**
 * Einstellungen im Spiel (Mods, Einer zu viel, Konfigurieren). Oben, was nur fuer den eigenen Bildschirm gilt,
 * darunter die Einstellungen der Welt. Auf einem fremden Server gibt es nur den oberen Teil.
 * <p>
 * Jede Aenderung schreibt die Datei neu, und Forge liest sie danach von selbst wieder ein. Damit sie nie halb
 * geschrieben gelesen wird, werden mehrere Aenderungen nacheinander mit etwas Abstand geschrieben.
 */
public final class SettingsScreen extends Screen {
    private static final double[] FREQUENCY = {0.25, 0.5, 0.75, 1, 1.25, 1.5, 2, 3, 4, 5};
    private static final double[] PROGRESS = {0, 0.25, 0.5, 0.75, 1, 1.5, 2, 3, 5, 10, 20};
    private static final double[] MINUTES = {0, 5, 10, 15, 20, 30, 45, 60, 90, 120};
    private static final double[] VOLUME = {0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 1, 1.1, 1.2, 1.3, 1.4, 1.5};

    private static final int WRITE_EVERY = 4;
    private static final Map<ForgeConfigSpec.ConfigValue<?>, Object> PENDING = new LinkedHashMap<>();
    private static int ticks;

    private final Screen last;
    private Options list;

    public SettingsScreen(Screen last) {
        super(text("title"));
        this.last = last;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("config.einerzuviel." + key, args);
    }

    /** Auf einem fremden Server bestimmt dessen Datei, nicht unsere. */
    private static boolean ownWorld() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null || mc.hasSingleplayerServer();
    }

    @Override
    protected void init() {
        double scroll = list == null ? 0 : list.getScrollAmount();
        list = new Options(minecraft, width, height, 32, height - 34);
        list.header(text("for_you"));
        list.pair(slider("lautstaerke", Config.VOLUME, VOLUME, SettingsScreen::percent), toggle("nebel", Config.FOG));
        list.pair(toggle("stille", Config.SILENCE), toggle("eigenerSkin", Config.SHOW_OWN_SKIN));
        if (ownWorld()) {
            list.header(text("for_world"));
            list.pair(toggle("aktiv", Config.ENABLED), slider("haeufigkeit", Config.FREQUENCY, FREQUENCY, SettingsScreen::percent));
            list.pair(slider("fortschritt", Config.PROGRESS, PROGRESS, SettingsScreen::percent),
                    new Steps("schonfristMinuten", MINUTES, current(Config.GRACE_MINUTES), v -> text("minutes", (int) v), v -> write(Config.GRACE_MINUTES, (int) v)));
            list.pair(toggle("nurNachts", Config.ONLY_AT_NIGHT), toggle("imKreativmodus", Config.IN_CREATIVE));
            list.pair(toggle("weltVeraendern", Config.CHANGE_WORLD), toggle("truhenUmraeumen", Config.CHANGE_CONTAINERS));
            list.pair(toggle("bauwerke", Config.BUILD_STRUCTURES), toggle("abmeldenErlaubt", Config.ALLOW_OPT_OUT));
            list.pair(toggle("aussetzer", Config.BLACKOUTS), toggle("aussetzerKostetZeit", Config.BLACKOUT_SKIPS_TIME));
        } else {
            list.header(text("server_decides"));
        }
        list.setScrollAmount(scroll);
        addRenderableWidget(list);
        addRenderableWidget(Button.builder(text("defaults"), b -> defaults()).bounds(width / 2 - 155, height - 27, 150, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 + 5, height - 27, 150, 20).build());
    }

    private void defaults() {
        Stream<ForgeConfigSpec.ConfigValue<?>> own = Stream.of(Config.VOLUME, Config.FOG, Config.SILENCE, Config.SHOW_OWN_SKIN);
        Stream<ForgeConfigSpec.ConfigValue<?>> world = Stream.of(Config.ENABLED, Config.FREQUENCY, Config.PROGRESS, Config.GRACE_MINUTES,
                Config.ONLY_AT_NIGHT, Config.IN_CREATIVE, Config.CHANGE_WORLD, Config.CHANGE_CONTAINERS, Config.BUILD_STRUCTURES,
                Config.ALLOW_OPT_OUT, Config.BLACKOUTS, Config.BLACKOUT_SKIPS_TIME);
        (ownWorld() ? Stream.concat(own, world) : own).forEach(SettingsScreen::reset);
        rebuildWidgets();
    }

    private static <T> void reset(ForgeConfigSpec.ConfigValue<T> value) {
        if (!value.getDefault().equals(current(value))) write(value, value.getDefault());
    }

    // ------------------------------------------------------------------ Schreiben

    private static <T> void write(ForgeConfigSpec.ConfigValue<T> value, T v) {
        PENDING.put(value, v);
    }

    /** Der eingestellte Wert, auch wenn er noch nicht geschrieben ist. */
    @SuppressWarnings("unchecked")
    private static <T> T current(ForgeConfigSpec.ConfigValue<T> value) {
        return PENDING.containsKey(value) ? (T) PENDING.get(value) : value.get();
    }

    /** Jeden Client-Tick, auch wenn das Menue schon geschlossen ist. */
    static void writeNext() {
        if (PENDING.isEmpty() || ++ticks % WRITE_EVERY != 0) return;
        writeOne(PENDING.keySet().iterator().next());
    }

    @SuppressWarnings("unchecked")
    private static <T> void writeOne(ForgeConfigSpec.ConfigValue<T> value) {
        value.set((T) PENDING.remove(value));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partial);
        g.drawCenteredString(font, title, width / 2, 13, 0xFFFFFF);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(last);
    }

    // ------------------------------------------------------------------ Bedienelemente

    private static Component percent(double v) {
        return Component.literal(Math.round(v * 100) + " %");
    }

    private static AbstractWidget toggle(String key, ForgeConfigSpec.BooleanValue value) {
        Tooltip tip = Tooltip.create(text(key + ".tooltip"));
        return CycleButton.onOffBuilder(current(value)).withTooltip(v -> tip).create(0, 0, 150, 20, text(key), (b, v) -> write(value, v));
    }

    private static AbstractWidget slider(String key, ForgeConfigSpec.DoubleValue value, double[] steps, DoubleFunction<Component> format) {
        return new Steps(key, steps, current(value), format, v -> write(value, v));
    }

    private interface Setter {
        void set(double value);
    }

    /** Schieberegler mit festen Stufen. */
    private static final class Steps extends AbstractSliderButton {
        private final Component name;
        private final double[] steps;
        private final DoubleFunction<Component> format;
        private final Setter setter;

        Steps(String key, double[] steps, double current, DoubleFunction<Component> format, Setter setter) {
            super(0, 0, 150, 20, Component.empty(), nearest(steps, current) / (double) (steps.length - 1));
            this.name = text(key);
            this.steps = steps;
            this.format = format;
            this.setter = setter;
            setTooltip(Tooltip.create(text(key + ".tooltip")));
            updateMessage();
        }

        private static int nearest(double[] steps, double v) {
            int best = 0;
            for (int i = 1; i < steps.length; i++) {
                if (Math.abs(steps[i] - v) < Math.abs(steps[best] - v)) best = i;
            }
            return best;
        }

        private int index() {
            return (int) Math.round(value * (steps.length - 1));
        }

        @Override
        protected void updateMessage() {
            setMessage(CommonComponents.optionNameValue(name, format.apply(steps[index()])));
        }

        @Override
        protected void applyValue() {
            value = index() / (double) (steps.length - 1);
            setter.set(steps[index()]);
        }
    }

    // ------------------------------------------------------------------ Liste

    private static final class Options extends ContainerObjectSelectionList<Row> {
        Options(Minecraft mc, int width, int height, int top, int bottom) {
            super(mc, width, height, top, bottom, 25);
            centerListVertically = false;
        }

        void header(Component text) {
            addEntry(new Row(text.copy().withStyle(ChatFormatting.GRAY), List.of()));
        }

        void pair(AbstractWidget left, AbstractWidget right) {
            addEntry(new Row(null, List.of(left, right)));
        }

        @Override
        public int getRowWidth() {
            return 320;
        }

        @Override
        protected int getScrollbarPosition() {
            return width / 2 + 170;
        }
    }

    private static final class Row extends ContainerObjectSelectionList.Entry<Row> {
        private final Component header;
        private final List<AbstractWidget> widgets;

        Row(Component header, List<AbstractWidget> widgets) {
            this.header = header;
            this.widgets = new ArrayList<>(widgets);
        }

        @Override
        public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY, boolean hovered, float partial) {
            int middle = left + width / 2;
            if (header != null) g.drawCenteredString(Minecraft.getInstance().font, header, middle, top + 8, 0xFFFFFF);
            for (int i = 0; i < widgets.size(); i++) {
                AbstractWidget w = widgets.get(i);
                w.setX(middle - 155 + i * 160);
                w.setY(top);
                w.render(g, mouseX, mouseY, partial);
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return widgets;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return widgets;
        }
    }
}
