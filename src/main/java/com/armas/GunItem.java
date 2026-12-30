package com.armas;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.TooltipDisplay;

public class GunItem extends Item {
	public static final String SLOTS = "SMGCK";
	public final GunStats stats;

	public GunItem(GunStats stats, Properties properties) {
		super(properties);
		this.stats = stats;
	}

	/** Los accesorios se guardan en custom_model_data: el modelo los lee directamente. */
	public static String attachment(ItemStack gun, char slot) {
		var data = gun.get(DataComponents.CUSTOM_MODEL_DATA);
		String id = data == null ? null : data.getString(SLOTS.indexOf(slot));
		return id == null ? "" : id;
	}

	public static boolean has(ItemStack gun, String id) {
		var data = gun.get(DataComponents.CUSTOM_MODEL_DATA);
		return data != null && data.strings().contains(id);
	}

	public static void setAttachment(ItemStack gun, char slot, String id) {
		List<String> ids = new ArrayList<>();
		for (char s : SLOTS.toCharArray()) ids.add(s == slot ? id : attachment(gun, s));
		gun.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), ids, List.of()));
	}

	public static int ammo(ItemStack gun) {
		return gun.getOrDefault(Armas.AMMO, 0);
	}

	public int magSize(ItemStack gun) {
		return has(gun, "extmag") ? stats.mag() + Math.max(2, stats.mag() / 3) : stats.mag();
	}

	public int reloadTicks(ItemStack gun) {
		float factor = has(gun, "quickmag") ? .7f : has(gun, "extmag") ? 1.1f : 1;
		return Math.round(stats.reload() * 20 * factor);
	}

	public float recoil(ItemStack gun) {
		float r = stats.recoil();
		if (has(gun, "compensator")) r *= .78f;
		if (has(gun, "flashhider")) r *= .9f;
		if (has(gun, "vertical")) r *= .82f;
		if (has(gun, "angled")) r *= .9f;
		if (has(gun, "tacstock")) r *= .87f;
		return r;
	}

	public static float zoom(ItemStack gun) {
		return switch (attachment(gun, 'S')) {
			case "x2" -> 2; case "x4" -> 4; case "x8" -> 8; case "holo" -> 1.35f; default -> 1.25f;
		};
	}

	@Override
	public boolean overrideOtherStackedOnMe(ItemStack self, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess carried) {
		if (other.getItem() instanceof AttachmentItem att && stats.slots().indexOf(att.slot) >= 0) {
			String old = attachment(self, att.slot);
			if (!old.isEmpty() && other.getCount() > 1) return true;
			setAttachment(self, att.slot, att.id);
			clampAmmo(self, player);
			if (old.isEmpty()) other.shrink(1); else carried.set(new ItemStack(Armas.ITEMS.get(old)));
			return true;
		}
		if (other.isEmpty() && action == ClickAction.SECONDARY) {
			for (char s : SLOTS.toCharArray()) {
				String id = attachment(self, s);
				if (id.isEmpty()) continue;
				setAttachment(self, s, "");
				clampAmmo(self, player);
				carried.set(new ItemStack(Armas.ITEMS.get(id)));
				return true;
			}
		}
		return false;
	}

	private void clampAmmo(ItemStack gun, Player player) {
		int extra = ammo(gun) - magSize(gun);
		if (extra <= 0) return;
		gun.set(Armas.AMMO, magSize(gun));
		player.getInventory().add(new ItemStack(Armas.ITEMS.get("ammo_" + stats.ammo()), extra));
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		out.accept(Component.literal("Daño " + Math.round(stats.damage()) + (stats.pellets() > 1 ? " x" + stats.pellets() : "")
			+ "  ·  " + Math.round(60 / stats.interval()) + " dpm  ·  " + ammo(stack) + "/" + magSize(stack)).withStyle(ChatFormatting.GRAY));
		int power = stack.getOrDefault(Armas.POWER, 0);
		if (power > 0) out.accept(Component.literal("Mejora nivel " + power).withStyle(ChatFormatting.GOLD));
		for (char s : stats.slots().toCharArray()) {
			String id = attachment(stack, s);
			String label = switch (s) { case 'S' -> "Mira"; case 'M' -> "Bocacha"; case 'G' -> "Empuñadura"; case 'C' -> "Cargador"; default -> "Culata"; };
			out.accept(Component.literal(label + ": ").append(id.isEmpty() ? Component.literal("—") : Component.translatable("item.armas." + id))
				.withStyle(id.isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.AQUA));
		}
	}
}
