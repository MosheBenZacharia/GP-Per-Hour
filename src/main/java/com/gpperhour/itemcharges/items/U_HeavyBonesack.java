/*
 * Copyright (c) 2023, Moshe Ben-Zacharia <https://github.com/MosheBenZacharia>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.gpperhour.itemcharges.items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.common.collect.ImmutableMap;
import com.google.gson.Gson;
import com.gpperhour.GPPerHourConfig;
import com.gpperhour.itemcharges.ChargedItem;
import com.gpperhour.itemcharges.ChargesItem;
import com.gpperhour.itemcharges.triggers.TriggerChatMessage;
import com.gpperhour.itemcharges.triggers.TriggerItem;
import com.gpperhour.itemcharges.triggers.TriggerItemContainer;
import com.gpperhour.itemcharges.triggers.TriggerItemDespawn;

import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.ItemManager;

/**
 * The regular bonesack is cosmetic, only the heavy bonesack (Rag and Bone Man III) stores bones.
 *
 * Picking up, filling and emptying to the bank don't have a chat message that names the bones, so
 * those are worked out from ground item and inventory changes. "Count bones" resyncs the contents.
 */
@Slf4j
public class U_HeavyBonesack extends ChargedItem
{
	private static final int CAPACITY = 28;
	// How long after a click the resulting inventory change can arrive.
	private static final int TRANSFER_TICKS = 2;

	// e.g. "Your bonesack currently contains: 11 x Dragon bones 3 x Babydragon bones"
	private static final Pattern checkPattern = Pattern.compile("(\\d+) x ([A-Za-z' ]+?)(?=[,.]| +\\d+ x |$)");

	// maps the name of the bones as it appears in the check message to corresponding item ID
	private static final Map<String, Integer> BONES_BY_NAME = ImmutableMap.<String, Integer>builder()
		.put("superior dragon bones", ItemID.DRAGON_BONES_SUPERIOR)
		.put("giant bones", ItemID.GIANT_BONES)
		.put("ourg bones", ItemID.ZOGRE_ANCESTRAL_BONES_OURG)
		.put("dagannoth bones", ItemID.DAGANNOTH_KING_BONES)
		.put("hydra bones", ItemID.HYDRA_BONES)
		.put("frost dragon bones", ItemID.FROST_DRAGON_BONES)
		.put("raurg bones", ItemID.ZOGRE_ANCESTRAL_BONES_RAURG)
		.put("lava dragon bones", ItemID.LAVA_DRAGON_BONES)
		.put("fayrg bones", ItemID.ZOGRE_ANCESTRAL_BONES_FAYG)
		.put("drake bones", ItemID.DRAKE_BONES)
		.put("dragon bones", ItemID.DRAGON_BONES)
		.put("wyvern bones", ItemID.WYVERN_BONES)
		.put("strykewyrm bones", ItemID.STRYKEWYRM_BONES)
		.put("wyrm bones", ItemID.WYRM_BONES)
		.put("bull bones", ItemID.BULL_BONES)
		.put("babydragon bones", ItemID.BABYDRAGON_BONES)
		.put("shaikahan bones", ItemID.TBWT_BEAST_BONES)
		.put("zogre bones", ItemID.ZOGRE_BONES)
		.put("wyrmling bones", ItemID.BABYWYRM_BONES)
		.put("gorilla bones", ItemID.MM_NORMAL_GORILLA_MONKEY_BONES)
		.put("bearded gorilla bones", ItemID.MM_BEARDED_GORILLA_MONKEY_BONES)
		.put("medium ninja monkey bones", ItemID.MM_MEDIUM_NINJA_MONKEY_BONES)
		.put("small ninja monkey bones", ItemID.MM_SMALL_NINJA_MONKEY_BONES)
		.put("burnt jogre bones", ItemID.TBWT_BURNT_JOGRE_BONES)
		.put("long bone", ItemID.DORGESH_CONSTRUCTION_BONE)
		.put("curved bone", ItemID.DORGESH_CONSTRUCTION_BONE_CURVED)
		.put("jogre bones", ItemID.TBWT_JOGRE_BONES)
		.put("big bones", ItemID.BIG_BONES)
		.put("bat bones", ItemID.BAT_BONES)
		.put("monkey bones", ItemID.MM_NORMAL_MONKEY_BONES)
		.put("small zombie monkey bones", ItemID.MM_SMALL_ZOMBIE_MONKEY_BONES)
		.put("large zombie monkey bones", ItemID.MM_LARGE_ZOMBIE_MONKEY_BONES)
		.put("wolf bones", ItemID.WOLF_BONES)
		.put("bones", ItemID.BONES)
		.put("burnt bones", ItemID.BONES_BURNT)
		.put("bleached bones", ItemID.SHADE_BLEACHED_BONES)
		.put("alan's bones", ItemID.ALAN_BONES)
		.build();

	private enum Transfer { NONE, FILL, EMPTY }

	private Transfer transfer = Transfer.NONE;
	private int transferTick;

	// Bones taken off the ground, and bones that arrived in the inventory, since the last game tick.
	private final List<Integer> pickedUpBones = new ArrayList<>();
	private final Map<Integer, Integer> bonesAddedToInventory = new HashMap<>();

	public U_HeavyBonesack(
		final Client client,
		final ClientThread client_thread,
		final ConfigManager configs,
		final ItemManager items,
		final ChatMessageManager chat_messages,
		final Notifier notifier,
		final Gson gson,
		final ScheduledExecutorService executorService
	) {
		super(ChargesItem.HEAVY_BONESACK, ItemID.HEAVY_BONESACK, client, client_thread, configs, items, chat_messages, notifier, gson, executorService);
		this.config_key = GPPerHourConfig.heavy_bonesack;
		this.zero_charges_is_positive = true;
		this.triggers_items = new TriggerItem[]{
			new TriggerItem(ItemID.HEAVY_BONESACK),
			new TriggerItem(ItemID.HEAVY_BONESACK_OPEN, true),
		};
		// No onItemClick() here: "Count bones" and "Empty" are in the "Check" submenu, which is clicked without a target.
		this.triggers_chat_messages = new TriggerChatMessage[]{
			// "Your bonesack is currently empty."
			// "You remove 2 sets of bones from your bonesack. The bonesack is now empty."
			new TriggerChatMessage("bonesack is (currently|now) empty").extraConsumer(message -> super.emptyOrClear()),
			new TriggerChatMessage("Your bonesack currently contains:").extraConsumer(this::onCheck),
		};
		this.triggers_item_containers = new TriggerItemContainer[]{
			new TriggerItemContainer(InventoryID.INV).extraConsumer(this::onInventoryChanged),
		};
		this.trigger_item_despawn = new TriggerItemDespawn(tileItem -> {
			if (isBone(tileItem.getId()))
				pickedUpBones.add(tileItem.getId());
		});
	}

	private static boolean isBone(int itemId)
	{
		return BONES_BY_NAME.containsValue(itemId);
	}

	private static boolean isBonesack(int itemId)
	{
		return itemId == ItemID.HEAVY_BONESACK || itemId == ItemID.HEAVY_BONESACK_OPEN;
	}

	private void onCheck(String message)
	{
		super.emptyOrClear();
		final Matcher matcher = checkPattern.matcher(message);
		while (matcher.find())
		{
			final Integer itemId = BONES_BY_NAME.get(matcher.group(2).trim().toLowerCase());
			if (itemId != null)
				super.addItems(itemId, Float.parseFloat(matcher.group(1)));
			else
				log.error("no bone match found for: " + matcher.group(2));
		}
	}

	@Override
	public void onMenuOptionClicked(final MenuOptionClicked event)
	{
		super.onMenuOptionClicked(event);

		final String option = event.getMenuOption();
		final String target = event.getMenuTarget().replaceAll("</?col.*?>", "");
		final boolean clickedBonesack = target.contains("onesack") || isBonesack(event.getItemId());

		if (clickedBonesack && (option.equals("Fill") || option.equals("Use") && target.contains("->")))
		{
			startTransfer(Transfer.FILL);
		}
		// "Empty" or "Empty-to-bank"
		else if (option.startsWith("Empty") && (clickedBonesack || target.isEmpty()))
		{
			final int interfaceId = WidgetUtil.componentToInterface(event.getParam1());
			if (clickedBonesack && (interfaceId == InterfaceID.BANKSIDE || interfaceId == InterfaceID.BANK_DEPOSITBOX))
				super.emptyOrClear();
			else
				startTransfer(Transfer.EMPTY);
		}
	}

	private void startTransfer(Transfer transfer)
	{
		this.transfer = transfer;
		this.transferTick = client.getTickCount();
	}

	private void onInventoryChanged()
	{
		final boolean transferring = transfer != Transfer.NONE && client.getTickCount() - transferTick <= TRANSFER_TICKS;

		for (Map.Entry<Integer, Integer> difference : differenceMap.entrySet())
		{
			final int itemId = difference.getKey();
			final int removed = difference.getValue();
			if (removed == 0 || !isBone(itemId))
				continue;

			if (removed < 0)
				bonesAddedToInventory.merge(itemId, -removed, Integer::sum);

			if (!transferring || itemQuantities == null)
				continue;

			if (transfer == Transfer.FILL && removed > 0)
			{
				super.addItems(itemId, (float) removed);
			}
			else if (transfer == Transfer.EMPTY && removed < 0)
			{
				// The "now empty" message may have already cleared the contents.
				final float stored = itemQuantities.getOrDefault(itemId, 0f);
				if (stored > 0)
					super.addItems(itemId, -Math.min(stored, -removed));
			}
		}
	}

	@Override
	public void onGameTick(final GameTick event)
	{
		// Wait for the end of the tick, bones that ended up in the inventory didn't go into the sack.
		for (Integer itemId : pickedUpBones)
		{
			final int inInventory = bonesAddedToInventory.getOrDefault(itemId, 0);
			if (inInventory > 0)
				bonesAddedToInventory.put(itemId, inInventory - 1);
			else if (itemQuantities != null && getItemCount() < CAPACITY)
				super.addItems(itemId, 1f);
		}
		pickedUpBones.clear();
		bonesAddedToInventory.clear();

		super.onGameTick(event);
	}
}
