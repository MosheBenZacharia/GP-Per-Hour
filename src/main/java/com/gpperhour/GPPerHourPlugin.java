/*
 * Copyright (c) 2023, Moshe Ben-Zacharia <https://github.com/MosheBenZacharia>, Eric Versteeg <https://github.com/erversteeg>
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
package com.gpperhour;

import static net.runelite.api.MenuAction.RUNELITE_OVERLAY_CONFIG;

import java.awt.image.BufferedImage;
import java.time.Instant;
import com.google.common.collect.ImmutableSet;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ScheduledExecutorService;

import javax.inject.Inject;
import javax.inject.Named;
import javax.swing.SwingUtilities;

import com.gpperhour.GoldDropManager.GoldDropDisplayMode;
import com.gpperhour.itemcharges.ChargedItemManager;
import com.gpperhour.weaponcharges.ChargedWeapon;
import com.gpperhour.weaponcharges.WeaponChargesManager;
import com.google.gson.Gson;
import com.google.inject.Provides;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.*;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.OverlayMenuClicked;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayMenuEntry;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.Text;

@PluginDescriptor(
	name = "GP Per Hour",
	description = "Track your gp/hr across various trips and save your sessions for later viewing.",
	tags = {
		"inventory",
		"total",
		"profit",
		"tracker",
		"loss",
		"gp",
		"per",
		"hour",
		"prices",
		"gold farming",
		"gp/hr"
	}
)

@Slf4j
public class GPPerHourPlugin extends Plugin
{
	private static final String plugin_version = "1.22";
	private static final String plugin_message = "" +
		"GP Per Hour " + plugin_version + ":<br>" +
				"* Fix lag with long sessions, value camphor, ironwood and rosewood seedlings, and group doses of Sailing potions and barbarian mixes.";
	static final int COINS = ItemID.COINS;
	// reclaim fees are paid from the bank or Death's coffer, so they never show up in the inventory
	private static final Pattern DEATH_FEE_PATTERN = Pattern.compile("Payment has been taken from your [^:]+: ([\\d,]+) x Coins");
	// bankers charge weapons with materials taken straight from the bank
	private static final Pattern BANKER_CHARGE_PATTERN = Pattern.compile("The banker charges your (.+?) using (.+)\\.");
	private static final Pattern BANKER_CHARGE_MATERIAL_PATTERN = Pattern.compile("([\\d,]+)x (.+)");
	static final int NO_PROFIT_LOSS_TIME = -1;
	static final int RUNEPOUCH_ITEM_ID = ItemID.BH_RUNE_POUCH;
	static final int DIVINE_RUNEPOUCH_ITEM_ID = ItemID.DIVINE_RUNE_POUCH;
	static final int RUNEPOUCH_TROUVER_ITEM_ID = ItemID.BH_RUNE_POUCH_TROUVER;
	static final int DIVINE_RUNEPOUCH_TROUVER_ITEM_ID = ItemID.DIVINE_RUNE_POUCH_TROUVER;
	// any of these give access to the quiver's extra ammo slot
	static final Set<Integer> DIZANAS_QUIVER_ITEM_IDS = ImmutableSet.of(
		ItemID.DIZANAS_QUIVER_UNCHARGED, ItemID.DIZANAS_QUIVER_UNCHARGED_TROUVER,
		ItemID.DIZANAS_QUIVER_CHARGED, ItemID.DIZANAS_QUIVER_CHARGED_TROUVER,
		ItemID.DIZANAS_QUIVER_INFINITE, ItemID.DIZANAS_QUIVER_INFINITE_TROUVER,
		ItemID.SKILLCAPE_MAX_DIZANAS, ItemID.SKILLCAPE_MAX_DIZANAS_TROUVER);
	public static final float roundAmount = 0.01f;

    // static item prices so that when ItemManager updates, the Profit / Loss value doesn't all of a sudden change
    // this is cleared and repopulated at the start of each new run (after bank) and whenever new items hit the inventory
    private static final Map<Integer, Float> itemPrices = new HashMap<>();
	//so we can do name lookups on the swing thread
	private static final Map<Integer, String> itemNames = new HashMap<>();
	// bumped whenever a price or name changes so cached ledgers of completed trips know to rebuild
	private static volatile int ledgerDataVersion;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	@Named("developerMode")
	@Getter
	private boolean developerMode;

	@Inject
	private ActiveTripOverlay tripOverlay;

	@Inject
	private WeaponChargesManager weaponChargesManager;

	@Inject
	private ChargedItemManager chargedItemManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	@Getter
	private Client client;

	@Inject
	private GPPerHourConfig config;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ItemManager itemManager;

	@Inject
	private LootingBagManager lootingBagManager;
	
	@Inject
	private EventBus eventBus;
	
	@Inject
	private ConfigManager configManager;
	
	@Inject
	private Gson gson;
	
    @Inject
    private ClientToolbar clientToolbar;
	
	@Inject
	private ChatMessageManager chat_messages;

	@Getter
	private SessionManager sessionManager;

	private GPPerHourPanel gpPerHourPanel;
	private ActiveSessionPanel activeSessionPanel;
	private SessionHistoryPanel sessionHistoryPanel;

	@Getter
	private TripData runData;

	@Inject
	private GoldDropManager goldDropManager;

	@Getter
	private TrackingMode mode = TrackingMode.TOTAL;

	@Getter
	private RunState state = RunState.NONE;
	@Getter
	private RunState previousState = RunState.NONE;

	@Getter @Setter
	private long totalGp = 0;
	private Long previousTotalGp = null;

	private long initialGp = 0;
	
    private BufferedImage icon;
    private NavigationButton navButton;
	private final Map<Integer, Float> inventoryQtyMap = new HashMap<>();
	private final Map<Integer, Float> equipmentQtyMap = new HashMap<>();
	private final Map<Integer, Float> rewardsQtyMap = new HashMap<>();
	private final HashSet<String> ignoredItems = new HashSet<>();
	private int depositInteractionTick;
	//if its been more than 30 ticks you probably cancelled your interaction
	private static final int interactionTickThreshold = 30;

	@Getter
	private Widget inventoryWidget;
	private ItemContainer inventoryItemContainer;
	private ItemContainer equipmentItemContainer;
	private boolean postNewRun = false;
	private long newRunTick = 0;
	private boolean expectingPutAnimation = false;

	// from ClueScrollPlugin
	private static final int[] RUNEPOUCH_AMOUNT_VARBITS = {
			VarbitID.RUNE_POUCH_QUANTITY_1, VarbitID.RUNE_POUCH_QUANTITY_2, VarbitID.RUNE_POUCH_QUANTITY_3, VarbitID.RUNE_POUCH_QUANTITY_4
	};
	private static final int[] RUNEPOUCH_RUNE_VARBITS = {
			VarbitID.RUNE_POUCH_TYPE_1, VarbitID.RUNE_POUCH_TYPE_2, VarbitID.RUNE_POUCH_TYPE_3, VarbitID.RUNE_POUCH_TYPE_4
	};
    @AllArgsConstructor
    public enum ValueMode {
        RUNELITE_VALUE        	("Runelite (Default)"),
        LOW_ALCHEMY_VALUE    	("Low Alchemy"),
        HIGH_ALCHEMY_VALUE     	("High Alchemy");
        private final String configName;
        @Override
        public String toString() { return configName; }
    }

	@Override
	protected void startUp() throws Exception
	{
		if (config.showTripOverlay())
			overlayManager.add(tripOverlay);
		if (config.goldDropsDisplayMode() == GoldDropDisplayMode.STATIC)
			overlayManager.add(goldDropManager);

		eventBus.register(lootingBagManager);
		eventBus.register(weaponChargesManager);
		eventBus.register(chargedItemManager);
		weaponChargesManager.startUp();
		
		sessionManager = new SessionManager(this, config, executor, gson);
		buildSidePanel();
		updatePanels();
		refreshIgnoredItems();
		checkLoadingState(true);

		//Migrate old settings
		if (config.goldDrops())
		{
			config.setGoldDropsDisplayMode(GoldDropDisplayMode.VANILLA);
			config.setGoldDrops(false);
		}
	}

	@Override
	protected void shutDown() throws Exception
	{
		overlayManager.remove(tripOverlay);
		overlayManager.remove(goldDropManager);
		eventBus.unregister(lootingBagManager);
		eventBus.unregister(weaponChargesManager);
		eventBus.unregister(chargedItemManager);
		weaponChargesManager.shutDown();
		clientToolbar.removeNavigation(navButton);
		if (this.currentProfileKey != null)
		{
			writeSavedData(this.currentProfileKey);
		}
	}

	private String currentProfileKey;

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged e)
	{
		checkLoadingState(false);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged gameStateChanged)
	{
		String profileKey = configManager.getRSProfileKey();
		if (profileKey != null)
		{
			writeSavedData(profileKey);
		}

		if (gameStateChanged.getGameState() == GameState.LOGGED_IN)
		{
			showChangelog();
		}
	}

	private void showChangelog()
	{
		String currentVersion = configManager.getConfiguration(GPPerHourConfig.GROUP, GPPerHourConfig.version);
		if (currentVersion == null || !currentVersion.equals(plugin_version)) {
			configManager.setConfiguration(GPPerHourConfig.GROUP, GPPerHourConfig.version, plugin_version);
			chat_messages.queue(QueuedMessage.builder()
				.type(ChatMessageType.CONSOLE)
				.runeLiteFormattedMessage(plugin_message)
				.build()
			);
		}
	}

	private void checkLoadingState(boolean isStartingUp)
	{
		String profileKey = configManager.getRSProfileKey();

		if (profileKey != null)
		{
			//getting profile for first time
			if (this.currentProfileKey == null || isStartingUp)
			{
				loadData();
			}
			//profile switched
			else if (!profileKey.equals(this.currentProfileKey))
			{
				writeSavedData(this.currentProfileKey);
				loadData();
			}
		}
		//lost profile somehow
		else if (this.currentProfileKey != null)
		{
			writeSavedData(this.currentProfileKey);
		}

		this.currentProfileKey = profileKey;
	}

	private void loadData()
	{
		lootingBagManager.loadConfigData();
		chargedItemManager.loadConfigData();
		sessionManager.reloadSessions();
		sessionManager.deleteAllTrips();
		sessionManager.stopTracking();
		runData = getSavedData();
		sessionManager.startTracking();
		previousTotalGp = null;
	}

	// must be called on the client thread, it refreshes the cached session stats the overlay reads every frame
	void updatePanels()
	{
		sessionManager.refreshActiveSessionStats();
		if (gpPerHourPanel.isActive() && gpPerHourPanel.isShowingActiveSession())
		{
			SessionStats sessionStats = sessionManager.getCachedActiveSessionStats();
			//ensure we load these after a restart
			if (sessionStats != null)
			{
				int version = getLedgerDataVersion();
				ensureSessionNameAndPriceLoaded(sessionStats);
				if (version != getLedgerDataVersion())
				{
					sessionManager.refreshActiveSessionStats();
				}
			}
			ActiveSessionPanel.TripsSnapshot snapshot = activeSessionPanel.buildSnapshot();
			SwingUtilities.invokeLater(() -> activeSessionPanel.updateTrips(snapshot));
		}
		if (gpPerHourPanel.isActive() && gpPerHourPanel.isShowingSessionHistory() && sessionManager.sessionHistoryDirty)
		{
			//ensure we load these after a restart
			for (SessionStats sessionStats : sessionManager.sessionHistory)
			{
				ensureSessionNameAndPriceLoaded(sessionStats);
			}
			SwingUtilities.invokeLater(() -> sessionHistoryPanel.updateSessions());
			sessionManager.sessionHistoryDirty = false;
		}
	}

	void ensureSessionNameAndPriceLoaded(SessionStats sessionStats)
	{
		for(Integer intialItemId : sessionStats.getInitialQtys().keySet())
		{
			ensureNameAndPriceLoaded(intialItemId);
		}
		for(Integer itemId : sessionStats.getQtys().keySet())
		{
			ensureNameAndPriceLoaded(itemId);
		}
	}

	// developer mode only: fills the session with made up trips to check performance with a long session
	void addFakeTrips()
	{
		List<Integer> itemIds = Arrays.asList(ItemID.LOBSTER, ItemID.SHARK, ItemID.MANTARAY, ItemID.IRON_ORE,
			ItemID.RUNITE_ORE, ItemID.COAL, ItemID.BONES, ItemID.BIG_BONES, ItemID.DRAGON_BONES, ItemID.DEATHRUNE,
			ItemID.NATURERUNE, ItemID.CHAOSRUNE, ItemID.LAWRUNE, ItemID.BLOODRUNE, ItemID.RUNE_PLATEBODY,
			ItemID.MAGIC_LOGS, ItemID.YEW_LOGS, ItemID.UNCUT_DIAMOND, ItemID.DRAGONHIDE_BLACK,
			ItemID._4DOSEPRAYERRESTORE, ItemID._4DOSE2RESTORE, ItemID.ABYSSAL_WHIP, ItemID.RANARR_SEED,
			ItemID.DRAGON_ARROWHEADS, ItemID.MCANNONBALL);
		for (Integer itemId : itemIds)
		{
			ensureNameAndPriceLoaded(itemId);
		}
		sessionManager.addFakeTrips(itemIds, 200);
	}

	void ensureNameAndPriceLoaded(Integer itemId)
	{
		if (!GPPerHourPlugin.itemNames.containsKey(itemId))
		{
			ItemComposition composition = itemManager.getItemComposition(itemId);
			putItemName(itemId, composition.getName());
		}
		if (!GPPerHourPlugin.itemPrices.containsKey(itemId))
		{
			putItemPrice(itemId, getPrice(itemId));
		}
	}

    private void buildSidePanel()
    {
        activeSessionPanel = new ActiveSessionPanel(this, config, itemManager, clientThread, sessionManager);
        activeSessionPanel.sidePanelInitializer();

		sessionHistoryPanel = new SessionHistoryPanel(this, config, itemManager, clientThread, sessionManager);

		gpPerHourPanel = new GPPerHourPanel(activeSessionPanel, sessionHistoryPanel);

        icon = ImageUtil.loadImageResource(getClass(), "/gpperhour-icon.png");
        navButton = buildNavButton();
		if (config.enableSessionPanel())
			clientToolbar.addNavigation(navButton);
    }

	@Subscribe(priority = -1)//run after xpdrop plugin to overwrite their colors
	public void onScriptPreFired(ScriptPreFired scriptPreFired)
	{
		goldDropManager.onScriptPreFired(scriptPreFired);
	}
	
    @Subscribe
    public void onGameTick(GameTick gameTick)
    {
		if (runData == null)
			return;
		updatePluginState(false);
		updateChargeableItemsNeedingCheck();

		if (this.state == RunState.RUN && !runData.isPaused)
		{
			runData.runtime +=  Constants.GAME_TICK_LENGTH;
		}

		checkTickProfit();

		// last and guarded, so a bug in the session ui can't stop trip tracking or gold drops
		try
		{
			updatePanels();
		}
		catch (Exception e)
		{
			log.error("failed to update session panels", e);
		}
    }

	// If profit total changed generate gold drop (nice animation for showing gold earn or loss)
	void checkTickProfit()
	{
		boolean isRun = this.state == RunState.RUN;

		if (!isRun)
			return;
		if (runData.isBankDelay)
			return;

		if (previousTotalGp == null)
		{
			previousTotalGp = Long.valueOf(totalGp);
			return;
		}
        long tickProfit = (totalGp - previousTotalGp);
		previousTotalGp = Long.valueOf(totalGp);
		//avoid rounding issues with charges
		if (Math.abs(tickProfit) <= 1l)
			return;

		//unpause run automatically
		if (runData.isPaused && config.autoResumeTrip())
		{
			runData.isPaused = false;
		}
		if (config.goldDropsDisplayMode() != GoldDropDisplayMode.DISABLED && 
			Math.abs(tickProfit) >= config.goldDropThreshold() &&
			((tickProfit > 0) || !config.onlyShowPositiveGoldDrops()))
		{
			goldDropManager.requestGoldDrop(tickProfit);
		}
	}

	@Provides
	GPPerHourConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(GPPerHourConfig.class);
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (event.getGroup().equals(GPPerHourConfig.GROUP))
		{
			if (event.getKey().equals(GPPerHourConfig.showTripOverlayKeyName))
			{
				if (config.showTripOverlay())
					overlayManager.add(tripOverlay);
				else
					overlayManager.remove(tripOverlay);
			}
			else if (event.getKey().equals(GPPerHourConfig.goldDropDisplayModeKey))
			{
				if (config.goldDropsDisplayMode() == GoldDropDisplayMode.STATIC)
					overlayManager.add(goldDropManager);
				else
					overlayManager.remove(goldDropManager);
			}
			else if (event.getKey().equals(GPPerHourConfig.enableSessionPanelKeyName))
			{
				if (config.enableSessionPanel())
					clientToolbar.addNavigation(navButton);
				else
					clientToolbar.removeNavigation(navButton);

				sessionManager.refreshSessionTracking();
			}
			else if (event.getKey().equals(GPPerHourConfig.enableSessionTrackingKeyName))
			{
				sessionManager.refreshSessionTracking();
			}
			else if (event.getKey().equals(GPPerHourConfig.sidePanelPositionKeyName))
			{
				clientToolbar.removeNavigation(navButton);
				//need to rebuild it for some reason (i think its a bug in core)
				navButton = buildNavButton();
				if (config.enableSessionPanel())
				{
					clientToolbar.addNavigation(navButton);
				}
			}
			else if (event.getKey().equals(GPPerHourConfig.ignoredItemsKey))
			{
				refreshIgnoredItems();
			}
			else if (event.getKey().equals(GPPerHourConfig.valueModeKey))
			{
				refreshPrices();
			}
			else if (event.getKey().equals(GPPerHourConfig.sessionLootGridMaxHeightKeyName))
			{
				if (activeSessionPanel != null)
				{
					activeSessionPanel.resetSessionLootGrid();
				}
			}
			else if (event.getKey().startsWith("tokkul"))
			{
				refreshPrice(ItemID.TZHAAR_TOKEN);
			}
			else if (event.getKey().startsWith("crystalShard"))
			{
				refreshPrice(ItemID.PRIF_CRYSTAL_SHARD);
			}
			else if (event.getKey().startsWith("crystalDust"))
			{
				refreshPrice(ItemID.PRIF_CRYSTAL_SHARD_CRUSHED);
			}
			else if (event.getKey().startsWith("mermaidsTear"))
			{
				refreshPrice(ItemID.FOSSIL_MERMAID_TEAR);
			}
			else if (event.getKey().startsWith("stardust"))
			{
				refreshPrice(ItemID.STAR_DUST);
			}
			else if (event.getKey().startsWith("unidentifiedMinerals"))
			{
				refreshPrice(ItemID.MGUILD_MINERALS);
			}
			else if (event.getKey().startsWith("goldenNugget"))
			{
				refreshPrice(ItemID.MOTHERLODE_NUGGET);
			}
			else if (event.getKey().startsWith("hallowedMark"))
			{
				refreshPrice(ItemID.HALLOWED_MARK);
			}
			else if (event.getKey().startsWith("abyssalPearls"))
			{
				refreshPrice(ItemID.ABYSSAL_PEARL);
			}
			else if (event.getKey().startsWith("brimstoneKey"))
			{
				refreshPrice(ItemID.KONAR_KEY);
			}
		}
	}

	private void refreshIgnoredItems()
	{
		ignoredItems.clear();

		String[] items = config.ignoredItems().split(",");
		for (int i=0;i<items.length;++i)
		{
			ignoredItems.add(items[i].trim().toLowerCase());
		}
	}

	private void refreshPrice(int itemID)
	{
		clientThread.invoke(()->{

			if (removeItemPrice(itemID) != null)
			{
				getPrice(itemID);
			}
		});
	}

	private NavigationButton buildNavButton()
	{
		return NavigationButton.builder().tooltip("GP Per Hour").icon(icon).priority(config.sidePanelPosition()).panel(gpPerHourPanel).build();
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (event.getType() != ChatMessageType.GAMEMESSAGE)
		{
			return;
		}

		String message = Text.removeTags(event.getMessage());

		Matcher bankerMatcher = BANKER_CHARGE_PATTERN.matcher(message);
		if (bankerMatcher.find())
		{
			onBankerCharge(bankerMatcher.group(1), bankerMatcher.group(2));
			return;
		}

		if (runData == null || !config.trackDeathCosts())
		{
			return;
		}

		Matcher matcher = DEATH_FEE_PATTERN.matcher(message);
		if (!matcher.find())
		{
			return;
		}

		// recorded like banked rewards but negative, so the fee is a coin loss for the trip it was paid in
		float fee = Float.parseFloat(matcher.group(1).replace(",", ""));
		runData.bankedItemQtys.merge(COINS, -fee, Float::sum);
		updatePluginState(false);
	}

	// adds the charges, and records the materials as a negative banked amount so the
	// charge components gained and the bank materials spent cancel out for the trip
	private void onBankerCharge(String weaponName, String materials)
	{
		ChargedWeapon weapon = ChargedWeapon.getChargedWeaponFromItemName(weaponName, id -> itemManager.getItemComposition(id).getName());
		if (weapon == null)
		{
			log.warn("banker charged an unknown weapon: {}", weaponName);
			return;
		}
		// adding to an unknown charge count would invent a total, so leave it for the next check to set
		if (weaponChargesManager.getCharges(weapon) == null)
		{
			return;
		}

		Map<Integer, Float> perChargeComponents = new HashMap<>(weapon.getChargeComponents(1, configManager));
		Map<Integer, Float> materialsUsed = new HashMap<>();
		int chargesAdded = 0;
		for (String material : materials.split(",? and |, "))
		{
			Matcher matcher = BANKER_CHARGE_MATERIAL_PATTERN.matcher(material.trim());
			if (!matcher.matches())
			{
				continue;
			}
			float qty = Float.parseFloat(matcher.group(1).replace(",", ""));
			Integer itemId = perChargeComponents.keySet().stream()
				.filter(id -> itemManager.getItemComposition(id).getName().equalsIgnoreCase(matcher.group(2)))
				.findFirst().orElse(null);
			if (itemId == null)
			{
				log.debug("banker charge material is not a charge component: {}", material);
				continue;
			}
			materialsUsed.put(itemId, qty);
			if (chargesAdded == 0)
			{
				chargesAdded = Math.round(qty / perChargeComponents.get(itemId));
			}
		}

		if (chargesAdded == 0)
		{
			return;
		}
		weaponChargesManager.addCharges(weapon, chargesAdded, true);

		if (runData != null)
		{
			for (Map.Entry<Integer, Float> entry : materialsUsed.entrySet())
			{
				runData.bankedItemQtys.merge(entry.getKey(), -entry.getValue(), Float::sum);
			}
			updatePluginState(false);
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		if (event.getGroupId() == InterfaceID.MISC_COLLECTION)
		{
			ItemContainer rewardsItemContainer = client.getItemContainer(InventoryID.MISC_RESOURCES_COLLECTED);
			if (rewardsItemContainer != null)
			{
				refreshQtyMap(rewardsQtyMap, rewardsItemContainer);
				for (int itemId: rewardsQtyMap.keySet())
				{
					runData.bankedItemQtys.merge(itemId, rewardsQtyMap.get(itemId), Float::sum);
				}
			}
		}

		updatePluginState(false);
	}

    @Subscribe
    public void onMenuOptionClicked(MenuOptionClicked event)
	{
		if ((event.getId() == ObjectID.BANK_DEPOSIT_BOX && event.getMenuAction() == MenuAction.WIDGET_TARGET_ON_GAME_OBJECT)
			|| (event.getId() == ObjectID.BANK_DEPOSIT_CHEST && event.getMenuAction() == MenuAction.WIDGET_TARGET_ON_GAME_OBJECT)
			|| event.getId() == ObjectID.GOTR_DEPOSITCHEST
			|| (event.getId() == ObjectID.TOA_POTTERY_BANKDEPOSIT && event.getMenuAction() == MenuAction.WIDGET_TARGET_ON_GAME_OBJECT)
			|| ((event.getId() == ObjectID.DOM_DESCEND_HOLE || event.getId() == ObjectID.DOM_DESCEND_HOLE_UNIQUE || event.getId() == ObjectID.DOM_CHEST_LOOT) && event.getMenuAction() == MenuAction.GAME_OBJECT_FIRST_OPTION)
		)
		{
			//user clicked on one of these but they might get to it at some later tick.
			expectingPutAnimation = true;
			depositInteractionTick = client.getTickCount();
		}

		if ("Bank-all".equals(event.getMenuOption()))
		{
			int inventory = -1;
			switch (WidgetUtil.componentToInterface(event.getParam1()))
			{
				case InterfaceID.RAIDS_REWARDS:
					inventory = InventoryID.RAIDS_REWARDS;
					break;
				case InterfaceID.FOSSIL_DRIFTNET:
					inventory = InventoryID.MACRO_CERTER;
					break;
				case InterfaceID.COLOSSEUM_REWARD_CHEST_2:
					inventory = InventoryID.COLOSSEUM_REWARDS;
					break;
				case InterfaceID.PMOON_REWARD:
					inventory = InventoryID.PMOON_REWARDINV;
					break;
				case InterfaceID.TOA_CHESTS:
					inventory = InventoryID.TOA_CHESTS;
					break;
				case InterfaceID.TOB_CHESTS:
					inventory = InventoryID.TOB_CHESTS;
					break;
				case InterfaceID.TRAWLER_REWARD:
					inventory = InventoryID.TRAWLER_REWARDINV;
					break;
				case InterfaceID.WILDY_LOOT_CHEST:
					inventory = InventoryID.LOOT_INV_ACCESS;
					break;
				case InterfaceID.DOM_END_LEVEL_UI:
					inventory = InventoryID.DOM_LOOTPILE;
					break;
				default:
					// log.debug("Unknown inventory for bank all, Interface ID: {}, Component ID: {}", WidgetUtil.componentToInterface(event.getParam1()), WidgetUtil.componentToId(event.getParam1()));
					break;
			}
			if (inventory != -1)
			{
				ItemContainer rewardsItemContainer = client.getItemContainer(inventory);
				if (rewardsItemContainer != null)
				{
					refreshQtyMap(rewardsQtyMap, rewardsItemContainer);
					for (int itemId: rewardsQtyMap.keySet())
					{
						runData.bankedItemQtys.merge(itemId, rewardsQtyMap.get(itemId), Float::sum);
					}
					updatePluginState(false);
				}
			}
		}
	}
	
	@Subscribe
	public void onAnimationChanged(final AnimationChanged event) {
		
		if (!expectingPutAnimation || (client.getTickCount() - depositInteractionTick) > interactionTickThreshold)
		{
			return;
		}
		if (event.getActor() == client.getLocalPlayer()) {
			
			if (event.getActor().getAnimation() == 834 //put item
				|| event.getActor().getAnimation() == 9402)//deposit runes
			{
				updatePluginState(true);
				expectingPutAnimation = false;
			}
		}
	}

	boolean isBanking()
	{
		//Collect on bank
		//Don't want it to appear there but have it count as bank still
		Widget collectOnBank = client.getWidget(402, 2);
		if (collectOnBank != null && !collectOnBank.isHidden())
			return true;
		//Grand exchange can be open while inventory widget is closed, same functionality as above
		Widget grandExchange = client.getWidget(InterfaceID.GeOffers.UNIVERSE);
		if (grandExchange != null && !grandExchange.isHidden())
			return true;
		//tool leprechauns
		Widget toolLeprechaun = client.getWidget(125, 0);
		if (toolLeprechaun != null && !toolLeprechaun.isHidden())
			return true;


		if (inventoryWidget == null || inventoryWidget.getCanvasLocation().getX() < 0 || inventoryWidget.isHidden())
		{
			//Shared by interfaces that replace the inventory, like the deposit box but also the rune pouch
			Widget sharedInventory = client.getWidget(InterfaceID.InvoverlayNoops.ITEMS);
			if (sharedInventory != null && !sharedInventory.isHidden())
			{
				inventoryWidget = sharedInventory;
				Widget depositBox = client.getWidget(InterfaceID.BankDepositbox.UNIVERSE);
				return depositBox != null && !depositBox.isHidden();
			}

			Widget [] altInventoryWidgets = new Widget[]
			{
				//Group Ironman Bank
				client.getWidget(725, 0),
				//Bank
				client.getWidget(InterfaceID.Bankside.ITEMS),
				//GE
				client.getWidget(InterfaceID.GeOffersSide.ITEMS),
				//Seed vault
				client.getWidget(InterfaceID.SeedVaultDeposit.INV),
				//Bank with equipment view open
				client.getWidget(InterfaceID.BANKSIDE, 4),
				//Bank with looting bag open
				client.getWidget(InterfaceID.BANKSIDE, 5),
				//Bank with rune pouch open
				client.getWidget(InterfaceID.BANKSIDE, 19),
				//COX storage open
				client.getWidget(InterfaceID.RAIDS_STORAGE_SIDE, 1)
			};

			for (Widget altInventoryWidget: altInventoryWidgets)
			{
				inventoryWidget = altInventoryWidget;
				if (inventoryWidget != null && !inventoryWidget.isHidden())
				{
					return true;
				}
			}
		}
		return false;
	}
	
	void updatePluginState(boolean forceBanking)
	{
		if (runData == null)
			return;
		inventoryWidget = client.getWidget(InterfaceID.Inventory.ITEMS);

		inventoryItemContainer = client.getItemContainer(InventoryID.INV);
		equipmentItemContainer = client.getItemContainer(InventoryID.WORN);

		if (config.inventoryOverlayDisplayMode() == ActiveTripOverlay.InventoryOverlayDisplayMode.INVENTORY_TOTAL)
		{
			setMode(TrackingMode.TOTAL);
		}
		else
		{
			setMode(TrackingMode.PROFIT_LOSS);
		}

		boolean isBank = runData.isFirstRun || forceBanking || isBanking();

		if (isBank)
		{
			setState(RunState.BANK);
		}
		else
		{
			setState(RunState.RUN);
		}

		boolean newRun = getPreviousState() == RunState.BANK && getState() == RunState.RUN;
		
		getRunData().itemQtys.clear();
		long inventoryTotal = getInventoryTotal(false);
		long equipmentTotal = getEquipmentTotal(false);
		long rewardsTotal = getRewardsTotal();

		long totalGp = inventoryTotal;
		if (getState() == RunState.RUN && getMode() == TrackingMode.PROFIT_LOSS)
		{
			totalGp += equipmentTotal + rewardsTotal;
		}

		setTotalGp(totalGp);

		if (newRun)
		{
			onNewRun();

			postNewRun = true;
			newRunTick = client.getTickCount();
		}
		else if (getPreviousState() != RunState.BANK && getState() == RunState.BANK)
		{
			onBank();
		}

		// check post new run, need to wait one tick because if you withdraw something and close the bank right after it shows up one tick later
		if (postNewRun && (client.getTickCount() - newRunTick) > 0)
		{
			//make sure user didn't open the bank back up in those two ticks
			if (getState() == RunState.RUN)
			{
				postNewRun();
			}
			else
			{
				getRunData().isBankDelay = false;
			}
			postNewRun = false;
		}
	}

	void onNewRun()
	{
		runData.isBankDelay = true;
		runData.runStartTime = Instant.now().toEpochMilli();

		previousTotalGp = null;
	}

	// to handle same tick bank closing
	void postNewRun()
	{
		runData.initialItemQtys.clear();
		runData.bankedItemQtys.clear();
		runData.itemQtys.clear();

		getInventoryTotal(true);
		getEquipmentTotal(true);

		if (mode == TrackingMode.PROFIT_LOSS)
		{
			initialGp = getInitialGp();
		}
		else
		{
			initialGp = 0;
		}

		runData.isBankDelay = false;
		writeSavedData(this.currentProfileKey);

		sessionManager.onTripStarted(runData);
	}

	void onBank()
	{
		runData.runEndTime = Instant.now().toEpochMilli();
		if (!runData.isFirstRun)
		{
			sessionManager.onTripCompleted(runData);
		}
		runData = createRunData();
		initialGp = 0;
	}

	long getInventoryTotal(boolean isNewRun)
	{
		if (inventoryItemContainer == null)
		{
			return 0l;
		}

		double totalGp = 0;
		refreshQtyMap(inventoryQtyMap, inventoryItemContainer);
		
		for (Integer itemId: inventoryQtyMap.keySet())
		{
			float gePrice = getPrice(itemId);
			float itemQty = inventoryQtyMap.get(itemId);
			totalGp += (itemQty * gePrice);
			updateRunData(isNewRun, itemId, itemQty, gePrice);
		}

		return (long) totalGp;
	}

	long getRewardsTotal()
	{
		double totalGp = 0;

		for (Integer itemId: runData.bankedItemQtys.keySet())
		{
			float gePrice = getPrice(itemId);
			float itemQty = runData.bankedItemQtys.get(itemId);
			totalGp += (itemQty * gePrice);
			updateRunData(false, itemId, itemQty, gePrice);
		}

		return (long) totalGp;
	}

    public void openConfiguration() {
		// We don't have access to the ConfigPlugin so let's just emulate an overlay click
		this.eventBus.post(new OverlayMenuClicked(new OverlayMenuEntry(RUNELITE_OVERLAY_CONFIG, null, null), this.tripOverlay));
    }

	public void refreshPrices()
	{
		List<Integer> itemIds = new LinkedList<>(itemPrices.keySet());
		for(Integer itemId : itemIds)
		{
			removeItemPrice(itemId);
		}
		for(Integer itemId : itemIds)
		{
			putItemPrice(itemId, getPrice(itemId));
		}
	}

	private void addChargedWeaponComponents(Map<Integer, Float> qtyMap)
	{
		Map<Integer, Float> chargedWeaponComponents = getChargedWeaponComponentQtyMap(qtyMap.keySet());
		for (int itemId: chargedWeaponComponents.keySet()) {
			qtyMap.merge(itemId, chargedWeaponComponents.get(itemId), Float::sum);
		}
	}

	private void addChargedItemComponents(Map<Integer, Float> qtyMap)
	{
		Map<Integer, Float> chargedItemComponents = getChargedItemQtyMap(qtyMap.keySet());
		for (int itemId: chargedItemComponents.keySet()) {
			qtyMap.merge(itemId, chargedItemComponents.get(itemId), Float::sum);
		}
	}

	long getEquipmentTotal(boolean isNewRun)
	{
		refreshQtyMap(equipmentQtyMap, equipmentItemContainer);

		double eTotal = 0;
		for (int itemId: equipmentQtyMap.keySet())
		{
			float qty = equipmentQtyMap.get(itemId);
			float gePrice = getPrice(itemId);
			eTotal += (qty * gePrice);
			updateRunData(isNewRun, itemId, qty, gePrice);
		}

		return (long) eTotal;
	}

	//avoid GC
	private final Map<Integer, Float> chargedWeaponComponentQtyMap = new HashMap<>();
	private Map<Integer, Float> getChargedWeaponComponentQtyMap(Set<Integer> itemIdsToCheck)
	{
		chargedWeaponComponentQtyMap.clear();
		for (int itemId: itemIdsToCheck) {
			if (weaponChargesManager.isChargeableWeapon(itemId) && weaponChargesManager.hasChargeData(itemId))
			{
				Map<Integer, Float> chargeComponents = weaponChargesManager.getChargeComponents(itemId);
				for (Integer chargeComponentItemId: chargeComponents.keySet())
				{
					chargedWeaponComponentQtyMap.merge(chargeComponentItemId, chargeComponents.get(chargeComponentItemId), Float::sum);
				}
			}
		}
		return chargedWeaponComponentQtyMap;
	}

	//avoid GC
	private final Map<Integer, Float> chargedItemQtyMap = new HashMap<>();
	private Map<Integer, Float> getChargedItemQtyMap(Set<Integer> itemIdsToCheck)
	{
		chargedItemQtyMap.clear();
		for (int itemId: itemIdsToCheck) {
			if (chargedItemManager.isChargeableItem(itemId) && chargedItemManager.hasChargeData(itemId))
			{
				Map<Integer, Float> itemContents = chargedItemManager.getItemQuantities(itemId);
				for (Integer itemContentId: itemContents.keySet())
				{
					chargedItemQtyMap.merge(itemContentId, itemContents.get(itemContentId), Float::sum);
				}
			}
		}
		return chargedItemQtyMap;
	}

	List<LedgerItem> getInventoryLedger()
	{
		List<LedgerItem> ledgerItems = new LinkedList<>();

		if (inventoryItemContainer == null)
		{
			return new LinkedList<>();
		}

		refreshQtyMap(inventoryQtyMap, inventoryItemContainer);

		for (Integer itemId: inventoryQtyMap.keySet())
		{
			final ItemComposition itemComposition = itemManager.getItemComposition(itemId);

			String itemName = itemComposition.getName();

			Float qty = inventoryQtyMap.get(itemId);

			Float price = itemPrices.get(itemId);
			if (price == null)
			{
				price = 1f;
			}

			ledgerItems.add(new LedgerItem(itemName, qty, price, itemId));
		}

		return ledgerItems;
	}


	void refreshQtyMap(Map<Integer,Float> qtyMap, ItemContainer container)
	{
		qtyMap.clear();
		if (container==null)
		{
			return;
		}

		boolean addedQuiverAmmo = false;
		final Item[] containerItems = container.getItems();
		for (int i = 0; i < containerItems.length; ++i)
		{
			int itemId = containerItems[i].getId();
			if (itemId == -1)
				continue;

			ItemComposition itemComposition = itemManager.getItemComposition(itemId);
			String itemName = itemComposition.getName();
			boolean ignore = ignoredItems.contains(itemName.toLowerCase());
			if (ignore) { continue; }
				
			qtyMap.merge(itemId, (float) containerItems[i].getQuantity(), Float::sum);

			if (itemId == RUNEPOUCH_ITEM_ID || itemId == DIVINE_RUNEPOUCH_ITEM_ID || itemId == RUNEPOUCH_TROUVER_ITEM_ID || itemId == DIVINE_RUNEPOUCH_TROUVER_ITEM_ID)
			{
				addRunepouchContents(qtyMap);
			}
			else if(itemId == ItemID.LOOTING_BAG || itemId == ItemID.LOOTING_BAG_OPEN)
			{
				lootingBagManager.addLootingBagContents(qtyMap);
			}
			else if (DIZANAS_QUIVER_ITEM_IDS.contains(itemId) && !addedQuiverAmmo)
			{
				addQuiverAmmo(qtyMap);
				addedQuiverAmmo = true;
			}
		}
		addChargedWeaponComponents(qtyMap);
		addChargedItemComponents(qtyMap);
		FractionalRemapper.Remap(qtyMap);
	}

	@Getter
	private final HashSet<String> chargeableItemsNeedingCheck = new HashSet<>();

	void updateChargeableItemsNeedingCheck()
	{
		chargeableItemsNeedingCheck.clear();
		if (this.state == RunState.BANK)
			return;

		checkQtyMapForCheck(inventoryQtyMap.keySet());
		checkQtyMapForCheck(equipmentQtyMap.keySet());
	}

	void checkQtyMapForCheck(Set<Integer> keySet)
	{
		for (Integer itemId : keySet)
		{
			if ((itemId == ItemID.LOOTING_BAG || itemId == ItemID.LOOTING_BAG_OPEN) && lootingBagManager.needsCheck())
			{
				chargeableItemsNeedingCheck.add("looting bag");
			}
			else if (weaponChargesManager.isChargeableWeapon(itemId) && !weaponChargesManager.hasChargeData(itemId))
			{
				chargeableItemsNeedingCheck.add(itemManager.getItemComposition(itemId).getName().toLowerCase());
			} 
			else if (chargedItemManager.isChargeableItem(itemId) && !chargedItemManager.hasChargeData(itemId))
			{
				chargeableItemsNeedingCheck.add(itemManager.getItemComposition(itemId).getName().toLowerCase());
			} 
		}
	}

	static int getLedgerDataVersion()
	{
		return ledgerDataVersion;
	}

	static void putItemPrice(int itemId, float price)
	{
		Float previous = itemPrices.put(itemId, price);
		if (previous == null || previous != price)
		{
			ledgerDataVersion++;
		}
	}

	static Float removeItemPrice(int itemId)
	{
		Float previous = itemPrices.remove(itemId);
		if (previous != null)
		{
			ledgerDataVersion++;
		}
		return previous;
	}

	static void putItemName(int itemId, String name)
	{
		if (!name.equals(itemNames.put(itemId, name)))
		{
			ledgerDataVersion++;
		}
	}

	static List<LedgerItem> getProfitLossLedger(Map<Integer, Float> initialQtys, Map<Integer, Float> qtys)
	{
		Map<Integer, Float> qtyDifferences = new HashMap<>(initialQtys.size());

		HashSet<Integer> combinedQtyKeys = new HashSet<>(initialQtys.size());
		combinedQtyKeys.addAll(qtys.keySet());
		combinedQtyKeys.addAll(initialQtys.keySet());

		for (Integer itemId: combinedQtyKeys)
		{
			Float initialQty = initialQtys.get(itemId);
			Float qty = qtys.get(itemId);

			if (initialQty == null)
			{
				initialQty = 0f;
			}

			if (qty == null)
			{
				qty = 0f;
			}

			qtyDifferences.put(itemId, qty - initialQty);
		}

		Map<String, LedgerItem> ledgerItems  = new HashMap<>(qtyDifferences.size());

		for (Integer itemId: qtyDifferences.keySet())
		{
			String name = itemNames.get(itemId);
			if (name == null)
			{
				continue;
			}
			Float price = itemPrices.get(itemId);
			if (price == null)
			{
				price = 1f;
			}

			Float qtyDifference = qtyDifferences.get(itemId);

			if (ledgerItems.containsKey(name))
			{
				ledgerItems.get(name).addQuantityDifference(qtyDifference);
			}
			else
			{
				if (price != 0)
				{
					ledgerItems.put(name, new LedgerItem(name, qtyDifference, price, itemId));
				}
			}
		}

		//filter out quantities less than round amount here!
		List<LedgerItem> ledgerItemsFiltered = new LinkedList<>();
		for (LedgerItem item : ledgerItems.values())
		{
			if (Math.abs(item.getQty()) > (roundAmount/2f))
			{
				ledgerItemsFiltered.add(item);
			}
		}

		return ledgerItemsFiltered;
	}

	// the extra ammo slot is stored in varps rather than an item container
	// (sunfire splinter charges are tracked by the charged weapon system, see ChargedWeapon.DIZANAS_QUIVER)
	private void addQuiverAmmo(Map<Integer, Float> qtyMap)
	{
		int ammoId = client.getVarpValue(VarPlayerID.DIZANAS_QUIVER_TEMP_AMMO);
		int ammoAmount = client.getVarpValue(VarPlayerID.DIZANAS_QUIVER_TEMP_AMMO_AMOUNT);
		if (ammoId <= 0 || ammoAmount <= 0)
		{
			return;
		}

		String ammoName = itemManager.getItemComposition(ammoId).getName();
		if (!ignoredItems.contains(ammoName.toLowerCase()))
		{
			qtyMap.merge(ammoId, (float) ammoAmount, Float::sum);
		}
	}

	// from ClueScrollPlugin
	private void addRunepouchContents(Map<Integer, Float> qtyMap)
	{
		EnumComposition runepouchEnum = client.getEnum(EnumID.RUNEPOUCH_RUNE);
		for (int i = 0; i < RUNEPOUCH_AMOUNT_VARBITS.length; i++)
		{
			int amount = client.getVarbitValue(RUNEPOUCH_AMOUNT_VARBITS[i]);
			if (amount <= 0)
			{
				continue;
			}

			int runeId = client.getVarbitValue(RUNEPOUCH_RUNE_VARBITS[i]);
			int itemId = runepouchEnum.getIntValue(runeId);
			ItemComposition itemComposition = itemManager.getItemComposition(itemId);
			String itemName = itemComposition.getName();
			boolean ignore = ignoredItems.contains(itemName.toLowerCase());
			if (runeId == 0 || ignore)
			{
				continue;
			}

			qtyMap.merge(itemId, (float) amount, Float::sum);
		}
	}

	void updateRunData(boolean isNewRun, int itemId, float itemQty, float gePrice)
	{
		if (itemId != COINS && !itemPrices.containsKey(itemId))
		{
			putItemPrice(itemId, gePrice);
		}

		putItemName(itemId, itemManager.getItemComposition(itemId).getName());

		if (isNewRun)
		{
			if (runData.initialItemQtys.containsKey(itemId))
			{
				runData.initialItemQtys.put(itemId, runData.initialItemQtys.get(itemId) + itemQty);
			}
			else
			{
				runData.initialItemQtys.put(itemId, itemQty);
			}
		}

		if (runData.itemQtys.containsKey(itemId))
		{
			runData.itemQtys.put(itemId, runData.itemQtys.get(itemId) + itemQty);
		}
		else
		{
			runData.itemQtys.put(itemId, itemQty);
		}
	}

	float getPrice(int itemId)
	{
		if (itemId == COINS)
			return 1f;
		if (itemId == ItemID.PLATINUM)
			return 1000f;
		if (itemPrices.containsKey(itemId))
		{
			return itemPrices.get(itemId);
		}
		else
		{
			Float remappedValue = ValueRemapper.remapPrice(itemId, this, config);
			if (remappedValue != null)
			{
				return remappedValue;
			}
			else
			{
				if (config.valueMode() == ValueMode.RUNELITE_VALUE)
				{
					return itemManager.getItemPrice(itemId);
				}
				else 
				{
					ItemComposition itemDef = itemManager.getItemComposition(itemId);
					// Only check prices for things with store prices
					int itemPrice = itemDef.getPrice();
					if (itemPrice <= 0)
					{
						return 0;
					}
					//Low alch is always 0.4 of store price, high alch is always 0.6 of store price
					return (config.valueMode() == ValueMode.LOW_ALCHEMY_VALUE) ? (itemPrice * .4f) : (itemPrice * .6f);
				}
			}
		}
	}

	void writeSavedData(String profileKey)
	{
		if (runData == null || runData.isFirstRun)
			return;
		executor.execute(() ->
		{
			String json = gson.toJson(runData);
			configManager.setConfiguration(GPPerHourConfig.GROUP, profileKey, "inventory_total_data", json);
		});
	}

	private TripData getSavedData()
	{
		String json = readData( "inventory_total_data");
		TripData savedData = null;
		try 
		{
			savedData = gson.fromJson(json, TripData.class);
		}
		catch(Exception e)
		{
			log.error("Failed to load run data from json: " + json, e);
		}

		if (savedData == null)
		{
			TripData runData = createRunData();
			runData.isFirstRun = true;
			return runData;
		}
		return savedData;
	}

	private TripData createRunData()
	{
		TripData data = new TripData();
		data.identifier = UUID.randomUUID().toString();
		return data;
	}

	private LinkedList<String> getIgnoredItems() {
		return new LinkedList<>(
			Arrays.asList(
				config.ignoredItems().split("\\s*,\\s*")
			)
		);
	}

	long elapsedRunTime()
	{
		if (runData.runStartTime == 0)
		{
			return NO_PROFIT_LOSS_TIME;
		}

		return runData.getRuntime();
	}

	void setMode(TrackingMode mode)
	{
		this.mode = mode;

		switch(mode)
		{
			case TOTAL:
				initialGp = 0;
				break;
			case PROFIT_LOSS:
				initialGp = getInitialGp();
				break;
		}
	}

	long getInitialGp()
	{
		if (runData == null)
			return 0;
		double value = 0;
		for (java.util.Map.Entry<Integer, Float> entry : runData.initialItemQtys.entrySet())
		{
			value += getPrice(entry.getKey()) * entry.getValue();
		}
		return (long) value;
	}

	void setState(RunState state)
	{
		this.previousState = this.state;
		this.state = state;
	}

	public long getProfitGp()
	{
		return totalGp - initialGp;
	}

	void saveData(String key, String data)
	{
		configManager.setRSProfileConfiguration(GPPerHourConfig.GROUP, key, data);
	}

	String readData(String key)
	{
		return configManager.getRSProfileConfiguration(GPPerHourConfig.GROUP, key);
	}

	<T> void saveData(String key, T data)
	{
		configManager.setRSProfileConfiguration(GPPerHourConfig.GROUP, key, data);
	}

	void deleteData(String key)
	{
		configManager.unsetRSProfileConfiguration(GPPerHourConfig.GROUP, key);
	}
}
