package com.yg.neipattern.platform.ui;

import java.io.DataInputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.cleanroommc.modularui.drawable.UITexture;

/**
 * Cropped sprite atlas shared by the upload window and the terminal buttons. The crops are plain MUI2
 * {@link UITexture} values, so they render exactly like the source mod's screens: fixed-size corners, stretched
 * edges and centre, and a draw size independent of the crop.
 *
 * <p>
 * Only the texture helper is kept from the source layout engine; the JSON page builder belongs to the other
 * interfaces, which this mod does not ship.
 */
public final class NativePageLayout {

    /** Panels are built on both the server and client threads. */
    private static final Map<String, int[]> IMAGE_SIZES = new ConcurrentHashMap<>();
    private static final Map<String, UITexture> TEXTURES = new ConcurrentHashMap<>();

    private NativePageLayout() {}

    public static UITexture texture(String id, int x, int y, int width, int height) {
        return texture(id, x, y, width, height, 0, 0);
    }

    public static UITexture texture(String id, int x, int y, int width, int height, int borderX, int borderY) {
        return texture(id, x, y, width, height, borderX, borderY, borderX, borderY);
    }

    /** UITextures are immutable, so every crop is built once instead of on each draw. */
    public static UITexture texture(String id, int x, int y, int width, int height, int left, int top, int right,
        int bottom) {
        String key = id + '#'
            + x
            + ','
            + y
            + ','
            + width
            + ','
            + height
            + ','
            + left
            + ','
            + top
            + ','
            + right
            + ','
            + bottom;
        return TEXTURES.computeIfAbsent(key, ignored -> {
            int[] image = IMAGE_SIZES.computeIfAbsent(id, NativePageLayout::imageSize);
            return UITexture.builder()
                .location(id)
                .imageSize(image[0], image[1])
                .subAreaXYWH(x, y, width, height)
                .adaptable(left, top, right, bottom)
                .build();
        });
    }

    private static int[] imageSize(String id) {
        net.minecraft.util.ResourceLocation location = new net.minecraft.util.ResourceLocation(id);
        String path = "/assets/" + location.getResourceDomain() + "/" + location.getResourcePath();
        var stream = NativePageLayout.class.getResourceAsStream(path);
        if (stream == null) throw new IllegalArgumentException("Missing source UI image: " + id);
        try (var input = new DataInputStream(stream)) {
            if (input.readLong() != 0x89504e470d0a1a0aL) throw new IllegalArgumentException("Not a PNG: " + id);
            input.readInt();
            if (input.readInt() != 0x49484452) throw new IllegalArgumentException("Missing PNG header: " + id);
            return new int[] { input.readInt(), input.readInt() };
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Cannot read source image header: " + id, error);
        }
    }
}
