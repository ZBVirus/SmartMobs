package dev.zbvirus.smartmobs.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.zbvirus.smartmobs.config.ConfigKeys;
import dev.zbvirus.smartmobs.config.SmartMobsConfigManager;
import dev.zbvirus.smartmobs.core.api.SmartMobsConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Vanilla-widget configuration screen for Smart Mobs.
 *
 * <p>Edits are allowed when a single-player integrated server exists or when no remote
 * server connection is active (for example from the main menu before entering a world);
 * changes are saved through the shared config manager, which atomically writes
 * {@code config/smartmobs.json} and notifies live server listeners. On remote multiplayer
 * connections the screen is read-only and points players at the op command or server file.
 */
public class SmartMobsConfigScreen extends Screen {
	private static final List<String> PROFILE_VALUES = List.of("low", "balanced", "high");
	private static final List<String> PERMISSION_VALUES = List.of("0", "1", "2", "3", "4");

	private final Screen parent;
	private final Map<String, String> values = new LinkedHashMap<>();
	private final List<LabelPosition> labels = new ArrayList<>();
	private boolean editable;
	private String errorMessage;

	public SmartMobsConfigScreen(Screen parent) {
		super(Component.translatable("screen.smartmobs.config.title"));
		this.parent = parent;
		SmartMobsConfig config = SmartMobsConfigManager.getInstance().get();
		for (String key : ConfigKeys.supportedKeys()) {
			values.put(key, ConfigKeys.getValue(config, key));
		}
	}

	/** Static factory for menus/mod loaders that want to open the screen later. */
	public static SmartMobsConfigScreen create(Screen parent) {
		return new SmartMobsConfigScreen(parent);
	}

	@Override
	protected void init() {
		super.init();
		this.labels.clear();
		this.editable = this.minecraft != null
				&& (this.minecraft.hasSingleplayerServer() || this.minecraft.getConnection() == null);
		List<String> keys = ConfigKeys.supportedKeys();
		int columns = 2;
		int rows = (keys.size() + columns - 1) / columns;
		int margin = 10;
		int columnGap = 10;
		int columnWidth = Math.max(80, (this.width - margin * 2 - columnGap) / 2);
		int labelWidth = Math.min(92, Math.max(48, columnWidth / 2));
		int widgetWidth = Math.max(36, columnWidth - labelWidth);
		int rowHeight = 20;
		int widgetHeight = 18;
		int startY = editable ? 24 : 34;

		for (int index = 0; index < keys.size(); index++) {
			String key = keys.get(index);
			int column = index / rows;
			int row = index % rows;
			int columnX = margin + column * (columnWidth + columnGap);
			int y = startY + row * rowHeight;
			labels.add(new LabelPosition(labelKey(key), columnX, y));
			addControl(key, columnX + labelWidth, y, widgetWidth, widgetHeight);
		}

		int footerY = this.height - 26;
		int buttonWidth = 110;
		int buttonHeight = 18;
		if (editable) {
			addRenderableWidget(Button.builder(Component.translatable("screen.smartmobs.config.button.save"),
					button -> save())
					.bounds(this.width / 2 - buttonWidth - 4, footerY, buttonWidth, buttonHeight)
					.build());
			addRenderableWidget(Button.builder(Component.translatable("screen.smartmobs.config.button.cancel"),
					button -> onClose())
					.bounds(this.width / 2 + 4, footerY, buttonWidth, buttonHeight)
					.build());
		} else {
			addRenderableWidget(Button.builder(Component.translatable("screen.smartmobs.config.button.done"),
					button -> onClose())
					.bounds(this.width / 2 - buttonWidth / 2, footerY, buttonWidth, buttonHeight)
					.build());
		}
	}

	private void addControl(String key, int x, int y, int width, int height) {
		if (isBooleanKey(key)) {
			Button button = Button.builder(toggleLabel(values.get(key)), pressed -> {
				boolean next = !Boolean.parseBoolean(values.get(key));
				values.put(key, Boolean.toString(next));
				pressed.setMessage(toggleLabel(Boolean.toString(next)));
			}).bounds(x, y, width, height).build();
			button.active = editable;
			addRenderableWidget(button);
		} else if (ConfigKeys.PERFORMANCE_PROFILE.equals(key)) {
			Button button = Button.builder(profileLabel(values.get(key)), pressed -> {
				int current = Math.max(0, PROFILE_VALUES.indexOf(values.get(key)));
				String next = PROFILE_VALUES.get((current + 1) % PROFILE_VALUES.size());
				values.put(key, next);
				pressed.setMessage(profileLabel(next));
			}).bounds(x, y, width, height).build();
			button.active = editable;
			addRenderableWidget(button);
		} else if (ConfigKeys.DEBUG_PERMISSION_LEVEL.equals(key)) {
			Button button = Button.builder(permissionLabel(values.get(key)), pressed -> {
				int current = Math.max(0, PERMISSION_VALUES.indexOf(values.get(key)));
				String next = PERMISSION_VALUES.get((current + 1) % PERMISSION_VALUES.size());
				values.put(key, next);
				pressed.setMessage(permissionLabel(next));
			}).bounds(x, y, width, height).build();
			button.active = editable;
			addRenderableWidget(button);
		} else {
			EditBox box = new EditBox(this.font, x, y, width, height, Component.translatable(labelKey(key)));
			box.setValue(values.getOrDefault(key, ""));
			box.setMaxLength(32);
			box.setResponder(value -> values.put(key, value));
			box.setEditable(editable);
			box.active = editable;
			addRenderableWidget(box);
		}
	}

	private static boolean isBooleanKey(String key) {
		return switch (key) {
			case ConfigKeys.MASTER_ENABLED,
					ConfigKeys.ANIMALS_ENABLED,
					ConfigKeys.MONSTERS_ENABLED,
					ConfigKeys.LEADERS_ENABLED,
					ConfigKeys.DEBUG_DEFAULT -> true;
			default -> false;
		};
	}

	private static String labelKey(String key) {
		return "screen.smartmobs.config.key." + key;
	}

	private static Component toggleLabel(String raw) {
		return Component.translatable(Boolean.parseBoolean(raw)
				? "screen.smartmobs.config.value.on"
				: "screen.smartmobs.config.value.off");
	}

	private static Component profileLabel(String raw) {
		String value = raw == null ? "balanced" : raw.toLowerCase(Locale.ROOT);
		return Component.translatable("screen.smartmobs.config.profile." + value);
	}

	private static Component permissionLabel(String raw) {
		return Component.translatable("screen.smartmobs.config.permission_value", raw == null ? "0" : raw);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		graphics.centeredText(this.font, this.title, this.width / 2, 6, 0xFFFFFFFF);
		if (!editable) {
			graphics.centeredText(this.font, Component.translatable("screen.smartmobs.config.read_only"),
					this.width / 2, 18, 0xFFFFFF55);
		}
		for (LabelPosition label : labels) {
			graphics.text(this.font, Component.translatable(label.key), label.x, label.y + 5, 0xFFFFFFFF);
		}
		if (errorMessage != null) {
			graphics.centeredText(this.font, Component.literal(errorMessage), this.width / 2,
					this.height - 38, 0xFFFF5555);
		}
	}

	private void save() {
		if (!editable) {
			closeToParent();
			return;
		}
		SmartMobsConfig next = SmartMobsConfigManager.getInstance().get();
		try {
			for (String key : ConfigKeys.supportedKeys()) {
				next = ConfigKeys.withValueClamped(next, key, values.get(key));
			}
		} catch (IllegalArgumentException e) {
			this.errorMessage = e.getMessage();
			return;
		}
		try {
			SmartMobsConfigManager.getInstance().replace(next);
		} catch (IOException e) {
			this.errorMessage = "Failed to save config: " + e.getMessage();
			return;
		}
		this.errorMessage = null;
		closeToParent();
	}

	private void closeToParent() {
		if (this.minecraft != null) {
			this.minecraft.setScreenAndShow(this.parent);
		}
	}

	@Override
	public void onClose() {
		closeToParent();
	}

	private record LabelPosition(String key, int x, int y) {
	}
}
