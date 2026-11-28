package com.gtlinepack.common.gui;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.Base64;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;

/**
 * ItemStack ↔ Base64(压缩NBT) 编解码：模块仓 GUI 的"服务端推送槽位内容"通道。
 * 客户端库存实时同步不可靠（需要重进游戏才刷新），改为服务端把槽内物品编码后走
 * StringSyncValue 推送，客户端用推送副本做识别/解码/预览。
 */
public final class ItemCodecs {

    private ItemCodecs() {}

    public static String encode(ItemStack stack) {
        if (stack == null) return "";
        try {
            NBTTagCompound tag = new NBTTagCompound();
            stack.writeToNBT(tag);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            CompressedStreamTools.writeCompressed(tag, new DataOutputStream(bos));
            return Base64.getEncoder()
                .encodeToString(bos.toByteArray());
        } catch (Throwable t) {
            return "";
        }
    }

    public static ItemStack decode(String data) {
        if (data == null || data.isEmpty()) return null;
        try {
            NBTTagCompound tag = CompressedStreamTools.readCompressed(
                new ByteArrayInputStream(
                    Base64.getDecoder()
                        .decode(data)));
            return tag == null ? null : ItemStack.loadItemStackFromNBT(tag);
        } catch (Throwable t) {
            return null;
        }
    }
}
