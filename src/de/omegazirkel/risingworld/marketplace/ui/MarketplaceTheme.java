package de.omegazirkel.risingworld.marketplace.ui;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import de.omegazirkel.risingworld.OZTools;
import net.risingworld.api.ui.UIElement;

/** Uses shared themes when supported by the installed version of OZ Tools. */
final class MarketplaceTheme {
    private static final Method COLOR;
    private static final Method BACKGROUND;

    static {
        Method color = null;
        Method background = null;
        try {
            Class<?> theme = Class.forName("de.omegazirkel.risingworld.tools.ui.theme.UITheme", false,
                    OZTools.class.getClassLoader());
            color = theme.getMethod("color", String.class, int.class);
            background = theme.getMethod("applyBackground", UIElement.class, String.class, int.class);
        } catch (ClassNotFoundException | NoSuchMethodException | LinkageError | SecurityException ignored) {
            // Older Tools releases use Marketplace's original colors.
        }
        COLOR = color;
        BACKGROUND = background;
    }

    private MarketplaceTheme() {
    }

    static int color(String role, int fallback) {
        if (COLOR != null) {
            try {
                return (Integer) COLOR.invoke(null, role, fallback);
            } catch (IllegalAccessException | InvocationTargetException | LinkageError | ClassCastException ignored) {
                // Keep the original color if the shared theme cannot be used.
            }
        }
        return fallback;
    }

    static void applyBackground(UIElement element, String role, int fallback) {
        if (BACKGROUND != null) {
            try {
                BACKGROUND.invoke(null, element, role, fallback);
                return;
            } catch (IllegalAccessException | InvocationTargetException | LinkageError ignored) {
                // Keep the original background if the shared theme cannot be used.
            }
        }
        element.setBackgroundColor(fallback);
    }
}
