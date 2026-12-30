package com.armas;

import net.minecraft.world.item.Item;

public class AttachmentItem extends Item {
	public final String id;
	public final char slot;

	public AttachmentItem(String id, char slot, Properties properties) {
		super(properties);
		this.id = id;
		this.slot = slot;
	}
}
