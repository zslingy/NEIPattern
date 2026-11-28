package com.yg.neipattern.platform.gt;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.tileentity.TileEntity;

import cpw.mods.fml.common.Loader;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

/**
 * The only slice of GregTech the upload code needs: whether GT is installed, and which input hatches and buses belong
 * to a formed controller. Every GregTech type is touched from a method body only, so the class loads without GT.
 */
public final class NativeGregTech {

    /**
     * The input lists moved between GT 5.09 minor releases, and a direct field reference fails inside the controller
     * tick when the field is absent, so they are resolved reflectively once.
     */
    private static final List<Field> INPUT_LISTS = inputLists(
        "mInputBusses",
        "mInputHatches",
        "mDualInputHatches",
        "mSmartInputHatches");

    private static final java.lang.reflect.Method CRAFTING_INPUT_MASTER = craftingInputMaster();

    private NativeGregTech() {}

    public static boolean isAvailable() {
        return Loader.isModLoaded("gregtech");
    }

    /** Input hatch and bus tiles of a formed multiblock controller. */
    public static List<TileEntity> inputTiles(Object machine) {
        if (!isAvailable() || !(machine instanceof MTEMultiBlockBase)) return Collections.emptyList();
        List<TileEntity> tiles = new ArrayList<>();
        for (Field field : INPUT_LISTS) {
            Object value;
            try {
                value = field.get(machine);
            } catch (IllegalAccessException ignored) {
                continue;
            }
            if (!(value instanceof List)) continue;
            for (Object hatch : (List<?>) value) {
                TileEntity base = hostTile(hatch);
                if (base != null) tiles.add(base);
                // A crafting input proxy feeds from its master buffer, which is where patterns are pushed.
                TileEntity master = hostTile(craftingInputMaster(hatch));
                if (master != null) tiles.add(master);
            }
        }
        return tiles;
    }

    private static TileEntity hostTile(Object machine) {
        if (!(machine instanceof IMetaTileEntity)) return null;
        IGregTechTileEntity base = ((IMetaTileEntity) machine).getBaseMetaTileEntity();
        return base instanceof TileEntity ? (TileEntity) base : null;
    }

    private static List<Field> inputLists(String... names) {
        List<Field> fields = new ArrayList<>();
        for (String name : names) {
            try {
                Field field = MTEMultiBlockBase.class.getDeclaredField(name);
                field.setAccessible(true);
                fields.add(field);
            } catch (ReflectiveOperationException | RuntimeException unavailable) {
                // Field absent in this GT build.
            }
        }
        return Collections.unmodifiableList(fields);
    }

    private static java.lang.reflect.Method craftingInputMaster() {
        try {
            return Class.forName("gregtech.common.tileentities.machines.MTEHatchCraftingInputSlave")
                .getMethod("getMaster");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException absent) {
            return null;
        }
    }

    private static Object craftingInputMaster(Object hatch) {
        if (CRAFTING_INPUT_MASTER == null || hatch == null
            || !CRAFTING_INPUT_MASTER.getDeclaringClass()
                .isInstance(hatch))
            return null;
        try {
            return CRAFTING_INPUT_MASTER.invoke(hatch);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return null;
        }
    }
}
