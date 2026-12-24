package com.gpperhour.itemcharges.items;

import com.google.gson.Gson;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.callback.ClientThread;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import org.junit.Before;
import org.junit.Test;

public class U_HeavyBonesackTest
{
	private static final int OPEN = ItemID.HEAVY_BONESACK_OPEN;
	private static final int CLOSED = ItemID.HEAVY_BONESACK;
	private static final int FROST = ItemID.FROST_DRAGON_BONES;
	private static final int INVENTORY = InterfaceID.INVENTORY << 16;
	private static final int BANK = InterfaceID.BANKSIDE << 16;
	private static final WorldPoint HERE = new WorldPoint(0, 0, 0);

	private int tick;
	private U_HeavyBonesack sack;

	/** Implements an interface, answering only the given methods. */
	@SuppressWarnings("unchecked")
	private static <T> T stub(Class<T> type, Map<String, Object> answers)
	{
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
			Object answer = answers.get(method.getName());
			if (answer instanceof java.util.function.Function)
				return ((java.util.function.Function<Object[], Object>) answer).apply(args);
			if (answer != null || !method.getReturnType().isPrimitive())
				return answer;
			return method.getReturnType() == boolean.class ? (Object) false : method.getReturnType() == void.class ? null : (Object) 0;
		});
	}

	private static java.util.function.Function<Object[], Object> answer(java.util.function.Function<Object[], Object> f)
	{
		return f;
	}

	@Before
	public void setUp()
	{
		Map<String, Object> client = new HashMap<>();
		client.put("getTickCount", answer(args -> tick));
		client.put("getLocalPlayer", stub(Player.class, Map.of("getWorldLocation", HERE)));
		client.put("getTopLevelWorldView", stub(WorldView.class, Map.of()));
		sack = new U_HeavyBonesack(stub(Client.class, client), new ClientThread(), null, null, null, null, new Gson(),
			stub(ScheduledExecutorService.class, Map.of()));
	}

	private void container(int containerId, int... itemIds)
	{
		Item[] items = Arrays.stream(itemIds).mapToObj(id -> new Item(id, 1)).toArray(Item[]::new);
		sack.onItemContainersChanged(new ItemContainerChanged(containerId, stub(ItemContainer.class, Map.of(
			"getId", containerId,
			"getItems", items,
			"contains", answer(args -> Arrays.stream(itemIds).anyMatch(id -> id == (int) args[0]))))));
	}

	private void inventory(int... itemIds)
	{
		container(InventoryID.INV, itemIds);
	}

	private void chat(String message)
	{
		sack.onChatMessage(new ChatMessage(null, ChatMessageType.GAMEMESSAGE, "", message, "", 0));
	}

	private void click(String option, String target, int itemId, int param1, MenuAction action, int id)
	{
		sack.onMenuOptionClicked(new MenuOptionClicked(stub(MenuEntry.class, Map.of(
			"getOption", option, "getTarget", target, "getItemId", itemId, "getParam1", param1,
			"getType", action, "getIdentifier", id))));
	}

	private void click(String option, String target, int itemId, int param1)
	{
		click(option, target, itemId, param1, MenuAction.CC_OP, 0);
	}

	private void take(int itemId)
	{
		click("Take", "<col=ff9040>Bones", -1, 0, MenuAction.GROUND_ITEM_THIRD_OPTION, itemId);
	}

	private void despawn(int itemId)
	{
		sack.onItemDespawned(new ItemDespawned(
			stub(Tile.class, Map.of("getWorldLocation", HERE)),
			stub(TileItem.class, Map.of("getId", itemId, "getQuantity", 1))));
	}

	private void nextTick()
	{
		sack.onGameTick(new GameTick());
		tick++;
	}

	private float count(int itemId)
	{
		return sack.getItemQuantities().getOrDefault(itemId, 0f);
	}

	private void assertTotal(int expected)
	{
		assertEquals(expected, sack.getItemQuantities().values().stream().mapToDouble(f -> f).sum(), 0);
	}

	private void startWith(int bones)
	{
		chat(bones == 0 ? "Your bonesack is currently empty." : "Your bonesack currently contains:<br>" + bones + " x Frost dragon bones");
	}

	@Test
	public void needsCheckUntilContentsAreKnown()
	{
		inventory(OPEN);
		take(FROST);
		despawn(FROST);
		nextTick();
		assertFalse(sack.hasChargeData());
		inventory(OPEN, FROST);
		click("Fill", "Heavy bonesack (open)", OPEN, INVENTORY);
		inventory(OPEN);
		assertFalse(sack.hasChargeData());
	}

	@Test
	public void checkReplacesContents()
	{
		inventory(CLOSED);
		startWith(5);
		chat("Your bonesack currently contains:<br>11 x Dragon bones<br>3 x Babydragon bones<br>2 x Bones");
		assertEquals(11, count(ItemID.DRAGON_BONES), 0);
		assertEquals(3, count(ItemID.BABYDRAGON_BONES), 0);
		assertEquals(2, count(ItemID.BONES), 0);
		assertTotal(16);
	}

	@Test
	public void pickupWhileOpenAddsBone()
	{
		inventory(OPEN);
		startWith(0);
		take(FROST);
		nextTick();
		despawn(FROST);
		nextTick();
		nextTick();
		assertEquals(1, count(FROST), 0);
	}

	@Test
	public void pickupWhileWornAndOpenAddsBone()
	{
		inventory();
		container(InventoryID.WORN, OPEN);
		startWith(0);
		take(FROST);
		despawn(FROST);
		nextTick();
		assertEquals(1, count(FROST), 0);
	}

	@Test
	public void pickupIntoInventoryIsNotCounted()
	{
		inventory(OPEN);
		startWith(0);
		take(FROST);
		despawn(FROST);
		inventory(OPEN, FROST);
		nextTick();
		take(FROST);
		inventory(OPEN, FROST, FROST);
		despawn(FROST);
		nextTick();
		assertTotal(0);
	}

	@Test
	public void pickupIsIgnoredWhenClosedFullOrNotABone()
	{
		inventory(CLOSED);
		startWith(1);
		take(FROST);
		despawn(FROST);
		nextTick();
		assertTotal(1);

		inventory(OPEN);
		take(ItemID.COINS);
		despawn(ItemID.COINS);
		nextTick();
		assertTotal(1);

		startWith(28);
		take(FROST);
		despawn(FROST);
		nextTick();
		assertTotal(28);
	}

	@Test
	public void fillOnlyCountsBones()
	{
		inventory(CLOSED, FROST, ItemID.SHARK, FROST, ItemID.BIG_BONES);
		startWith(2);
		click("Fill", "<col=ff9040>Heavy bonesack</col>", CLOSED, INVENTORY);
		nextTick();
		inventory(CLOSED, -1, -1, -1, -1);
		assertEquals(4, count(FROST), 0);
		assertEquals(1, count(ItemID.BIG_BONES), 0);
		assertTotal(5);
	}

	@Test
	public void useBoneOnSackAddsBone()
	{
		inventory(CLOSED, FROST);
		startWith(0);
		click("Use", "<col=ff9040>Frost dragon bones</col><col=ffffff> -> <col=ff9040>Heavy bonesack</col>", CLOSED, INVENTORY);
		inventory(CLOSED, -1);
		assertEquals(1, count(FROST), 0);
	}

	@Test
	public void losingBonesWithoutFillingIsNotCounted()
	{
		inventory(CLOSED, FROST);
		startWith(1);
		click("Bury", "Frost dragon bones", FROST, INVENTORY);
		inventory(CLOSED, -1);
		assertTotal(1);
	}

	@Test
	public void partialEmptyFromSubmenuWithoutTarget()
	{
		inventory(CLOSED);
		startWith(5);
		click("Empty", "", -1, INVENTORY);
		nextTick();
		inventory(CLOSED, FROST, FROST);
		assertEquals(3, count(FROST), 0);
	}

	@Test
	public void fullEmptyInEitherEventOrder()
	{
		String message = "You remove 2 sets of bones from your bonesack. The bonesack is now empty.";
		inventory(CLOSED);
		startWith(2);
		click("Empty", "", -1, INVENTORY);
		chat(message);
		inventory(CLOSED, FROST, FROST);
		assertTotal(0);

		inventory(CLOSED);
		tick += 10;
		startWith(2);
		click("Empty", "", -1, INVENTORY);
		inventory(CLOSED, FROST, FROST);
		chat(message);
		assertTotal(0);
	}

	@Test
	public void emptyToBank()
	{
		inventory(CLOSED);
		for (String option : new String[]{"Empty", "Empty-to-bank"})
		{
			startWith(28);
			click(option, "Heavy bonesack", CLOSED, BANK);
			assertTotal(0);
		}
		startWith(28);
		chat("You empty all of your containers into the bank.");
		assertTotal(0);
	}

	@Test
	public void emptyingSomethingElseInTheBankKeepsBones()
	{
		inventory(CLOSED);
		startWith(28);
		click("Empty", "Herb sack", ItemID.SLAYER_HERB_SACK, BANK);
		assertTotal(28);
	}
}
