package com.gpperhour;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import org.junit.Test;

public class BankDetectionTest
{
	private static final int SHARED_INVENTORY = InterfaceID.InvoverlayNoops.ITEMS;

	/** A plugin whose client only has the given widgets on screen, none of them the regular inventory. */
	private static GPPerHourPlugin pluginWithVisible(int... componentIds) throws Exception
	{
		Widget visible = (Widget) Proxy.newProxyInstance(Widget.class.getClassLoader(), new Class<?>[]{Widget.class},
			(proxy, method, args) -> method.getName().equals("isHidden") ? (Object) false
				: method.getName().equals("getCanvasLocation") ? new Point(0, 0) : null);
		Client client = (Client) Proxy.newProxyInstance(Client.class.getClassLoader(), new Class<?>[]{Client.class},
			(proxy, method, args) -> {
				if (!method.getName().equals("getWidget"))
					return null;
				int id = args.length == 2 ? ((int) args[0] << 16) | (int) args[1] : (int) args[0];
				return Arrays.stream(componentIds).anyMatch(c -> c == id) ? visible : null;
			});

		GPPerHourPlugin plugin = new GPPerHourPlugin();
		Field field = GPPerHourPlugin.class.getDeclaredField("client");
		field.setAccessible(true);
		field.set(plugin, client);
		return plugin;
	}

	@Test
	public void runePouchIsNotABank() throws Exception
	{
		GPPerHourPlugin plugin = pluginWithVisible(InterfaceID.RunePouch.UNIVERSE, SHARED_INVENTORY);
		assertFalse(plugin.isBanking());
		// the trip overlay is still drawn above the inventory
		assertNotNull(plugin.getInventoryWidget());
	}

	@Test
	public void banksAreStillDetected() throws Exception
	{
		assertEquals(true, pluginWithVisible(InterfaceID.BankDepositbox.UNIVERSE, SHARED_INVENTORY).isBanking());
		assertEquals(true, pluginWithVisible(InterfaceID.Bankside.ITEMS).isBanking());
		// bank with rune pouch open
		assertEquals(true, pluginWithVisible(InterfaceID.Bankside.RUNEPOUCH_CONTAINER).isBanking());
		assertFalse(pluginWithVisible().isBanking());
	}
}
