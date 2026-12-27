package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.core.PlayerMind;
import de.nacedev.einerzuviel.core.logic.Dice;
import de.nacedev.einerzuviel.memory.Habits;
import de.nacedev.einerzuviel.memory.Routine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;

import java.util.ArrayList;
import java.util.List;

/** Was das Wesen schreibt: Uebungen deines Namens und ein Buch in der Ich-Form, das von dir handelt. */
final class Handwriting {
    private Handwriting() {}

    /**
     * Zeilen, auf denen ein Name geuebt wird. Von Schild zu Schild ({@code skill} 0 bis 3) wird es besser.
     */
    static List<String> practice(String name, int lines, int skill, Dice dice) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < lines; i++) {
            float right = Math.min(1f, (skill * lines + i) / (4f * lines - 1f));
            out.add(attempt(name, right, dice));
        }
        return out;
    }

    private static String attempt(String name, float right, Dice dice) {
        if (right >= 0.97f || name.isEmpty()) return name;
        char[] c = name.toCharArray();
        int length = Math.max(1, Math.round(c.length * Math.min(1f, 0.25f + right)));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < length; i++) {
            float r = dice.nextFloat();
            if (r < right || c.length < 2) b.append(c[i]);
            else if (r < right + (1 - right) * 0.4f) b.append(c[Math.min(c.length - 1, i + 1)]);
            else if (r < right + (1 - right) * 0.7f) b.append(Character.isUpperCase(c[i]) ? Character.toLowerCase(c[i]) : Character.toUpperCase(c[i]));
            else if (i > 0) b.append(c[i - 1]);
        }
        return b.length() == 0 ? name.substring(0, 1) : b.toString();
    }

    static void write(ServerLevel level, BlockPos pos, List<String> lines) {
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            SignText text = new SignText();
            for (int i = 0; i < Math.min(4, lines.size()); i++) {
                text = text.setMessage(i, Component.literal(lines.get(i)));
            }
            sign.setText(text, true);
            sign.setChanged();
        }
    }

    /** Ein Buch, das laut Einband du selbst geschrieben hast. Die Zahlen stimmen. */
    static ItemStack book(String name, PlayerMind mind) {
        Habits h = mind.habits;
        List<Component> pages = new ArrayList<>();
        pages.add(page("1", firstSteps(mind)));
        pages.add(page("2", h.doors, h.containers));
        pages.add(page("3", h.lookBehinds));
        pages.add(page("4", h.secondsStill / 60, h.nights));
        if (h.greetings > 0) pages.add(page("greeting"));
        if (h.blackouts > 0) pages.add(page("blackout", h.blackouts));
        pages.add(page("last", name));

        ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
        CompoundTag tag = stack.getOrCreateTag();
        tag.putString("title", name.length() > 32 ? name.substring(0, 32) : name);
        tag.putString("author", name);
        ListTag list = new ListTag();
        for (Component c : pages) list.add(StringTag.valueOf(Component.Serializer.toJson(c)));
        tag.put("pages", list);
        return stack;
    }

    private static Component page(String key, Object... args) {
        return Component.translatable("book.einerzuviel.page." + key, args);
    }

    /** "Zuerst die Tuer. Dann die Truhe." aus der letzten aufgezeichneten Runde. */
    private static Component firstSteps(PlayerMind mind) {
        MutableComponent text = Component.empty();
        if (mind.routines.isEmpty()) return text;
        int n = 0;
        Routine.Act last = null;
        for (Routine.Event e : mind.routines.get(mind.routines.size() - 1).events()) {
            String what = switch (e.act()) {
                case DOOR_OPEN, DOOR_CLOSE -> "door";
                case CONTAINER_OPEN -> "chest";
                case BED -> "bed";
                case WORK -> "work";
                default -> null;
            };
            if (what == null || e.act() == last) continue;
            last = e.act();
            text.append(Component.translatable("book.einerzuviel.step." + (n == 0 ? "first." : "then.") + what)).append(" ");
            if (++n >= 5) break;
        }
        return text;
    }
}
