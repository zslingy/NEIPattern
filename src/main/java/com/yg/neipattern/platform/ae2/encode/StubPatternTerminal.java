package com.yg.neipattern.platform.ae2.encode;

import java.util.Collections;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.parts.IPatternTerminal;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.AECableType;
import appeng.api.util.IConfigManager;
import appeng.helpers.PatternEncodingHelper;
import appeng.items.contents.PinsHandler;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.tile.inventory.IAEStackInventory;
import appeng.tile.inventory.InvOperation;

/**
 * A pattern terminal that exists only for the duration of one encode.
 *
 * <p>
 * AE2 writes a pattern by reading a terminal's two AE2 ingredient inventories and its two pattern item slots, then
 * calling back into the caller. Nothing on the path needs a grid, a world position or a container, so this stand-in
 * lets a NEI recipe page be encoded without opening a pattern terminal. Slot 0 holds the blank pattern to spend, slot 1
 * receives the encoded one, exactly as AE2's own terminal lays them out.
 * </p>
 */
public final class StubPatternTerminal implements IPatternTerminal {

    /** AE2's pattern inventory: blank in slot 0, encoded out in slot 1. */
    public static final int BLANK_SLOT = 0, OUTPUT_SLOT = 1;

    private final IAEStackInventory inputs;
    private final IAEStackInventory outputs;
    private final AppEngInternalInventory pattern = new AppEngInternalInventory(this, 2);
    private boolean crafting;
    private boolean substitution;
    private boolean canBeSubstitution;

    public StubPatternTerminal(int inputSize, int outputSize) {
        this.inputs = new IAEStackInventory(this, Math.max(1, inputSize), StorageName.CRAFTING_INPUT);
        this.outputs = new IAEStackInventory(this, Math.max(1, outputSize), StorageName.CRAFTING_OUTPUT);
    }

    public void setInput(int slot, IAEStack<?> stack) {
        if (stack != null) inputs.putAEStackInSlot(slot, stack);
    }

    public void setOutput(int slot, IAEStack<?> stack) {
        if (stack != null) outputs.putAEStackInSlot(slot, stack);
    }

    /** Puts the blank pattern this encode will spend; the caller accounts for it only after a success. */
    public void reserveBlank(ItemStack blank) {
        pattern.setInventorySlotContents(BLANK_SLOT, blank);
    }

    public ItemStack encodedOutput() {
        return pattern.getStackInSlot(OUTPUT_SLOT);
    }

    /** Runs AE2's own encode with this terminal as the source of ingredients. */
    public boolean encode(IEnergySource energy, IMEMonitor<IAEItemStack> monitor, BaseActionSource source,
        String playerName, World world) {
        return PatternEncodingHelper.encode(this, energy, monitor, source, playerName, world);
    }

    @Override
    public IAEStackInventory getAEInventoryByName(StorageName name) {
        if (name == StorageName.CRAFTING_INPUT) return inputs;
        if (name == StorageName.CRAFTING_OUTPUT) return outputs;
        return null;
    }

    @Override
    public void saveAEStackInv() {}

    @Override
    public boolean isCraftingRecipe() {
        return crafting;
    }

    @Override
    public void setCraftingRecipe(boolean value) {
        crafting = value;
    }

    @Override
    public boolean isSubstitution() {
        return substitution;
    }

    @Override
    public void setSubstitution(boolean value) {
        substitution = value;
    }

    @Override
    public boolean canBeSubstitution() {
        return canBeSubstitution;
    }

    @Override
    public void setCanBeSubstitution(boolean value) {
        canBeSubstitution = value;
    }

    @Override
    public IInventory getInventoryByName(String name) {
        return pattern;
    }

    @Override
    public void exPatternTerminalCall(IAEStack<?>[] inputs, IAEStack<?>[] outputs) {}

    @Override
    public Iterable<PatternEncodeListener> getPatternEncodeListeners() {
        return Collections.emptyList();
    }

    @Override
    public void addPatternEncodeListeners(PatternEncodeListener listener) {}

    @Override
    public void removePatternEncodeListeners(PatternEncodeListener listener) {}

    @Override
    public IMEMonitor<IAEItemStack> getItemInventory() {
        return null;
    }

    @Override
    public IMEMonitor<?> getMEMonitor(IAEStackType<?> type) {
        return null;
    }

    @Override
    public IConfigManager getConfigManager() {
        return null;
    }

    @Override
    public void updateSetting(IConfigManager manager, Enum setting, Enum value) {}

    @Override
    public IInventory getViewCellStorage() {
        return null;
    }

    @Override
    public void saveChanges() {}

    @Override
    public void onChangeInventory(IInventory inventory, int slot, InvOperation operation, ItemStack removed,
        ItemStack added) {}

    @Override
    public PinsHandler getPinsHandler(EntityPlayer player) {
        return null;
    }

    @Override
    public IGrid getGrid() {
        return null;
    }

    @Override
    public IGridNode getActionableNode() {
        return null;
    }

    @Override
    public IGridNode getGridNode(ForgeDirection direction) {
        return null;
    }

    @Override
    public AECableType getCableConnectionType(ForgeDirection direction) {
        return AECableType.NONE;
    }

    @Override
    public void securityBreak() {}
}
