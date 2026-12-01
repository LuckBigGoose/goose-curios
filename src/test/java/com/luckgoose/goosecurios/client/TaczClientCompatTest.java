package com.luckgoose.goosecurios.client;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.api.item.gun.GunItemManager;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import com.tacz.guns.resource.index.CommonGunIndex;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.RegistryObject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TaczClientCompatTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void previewUsesARegisteredGunIdAndTheOfficialBuilder() {
        var id = new ResourceLocation("pack:rifle");
        var gun = mock(AbstractGunItem.class);
        var bare = mock(ItemStack.class);
        when(bare.getItem()).thenReturn(gun);
        var index = mock(ClientGunIndex.class);
        when(index.getItemType()).thenReturn("modern_kinetic");
        @SuppressWarnings("unchecked")
        RegistryObject<AbstractGunItem> registered = mock(RegistryObject.class);
        when(registered.isPresent()).thenReturn(true);
        when(registered.get()).thenReturn(gun);
        var builder = mock(GunItemBuilder.class);
        var preview = mock(ItemStack.class);
        var commonIndex = mock(CommonGunIndex.class);
        when(builder.setId(id)).thenReturn(builder);
        when(builder.build()).thenReturn(preview);
        try (var api = mockStatic(TimelessAPI.class);
             var manager = mockStatic(GunItemManager.class);
             var builders = mockStatic(GunItemBuilder.class)) {
            api.when(TimelessAPI::getAllClientGunIndex).thenReturn(Set.of(Map.entry(id, index)));
            api.when(() -> TimelessAPI.getCommonGunIndex(id)).thenReturn(Optional.of(commonIndex));
            manager.when(() -> GunItemManager.getGunItemRegistryObject("modern_kinetic")).thenReturn(registered);
            builders.when(GunItemBuilder::create).thenReturn(builder);
            assertTrue(TaczClientCompat.isGun(bare));
            assertSame(preview, TaczClientCompat.representativeGun(bare));
            verify(builder).setId(id);
            api.when(() -> TimelessAPI.getCommonGunIndex(id)).thenReturn(Optional.empty());
            assertSame(ItemStack.EMPTY, TaczClientCompat.representativeGun(bare));
            verify(builder, times(1)).build();
        }
    }

    @Test void missingGunPacksLeaveNoBrokenItemToRender() {
        try (var api = mockStatic(TimelessAPI.class)) {
            api.when(TimelessAPI::getAllClientGunIndex).thenReturn(Set.of());
            assertSame(ItemStack.EMPTY, TaczClientCompat.representativeGun(mock(ItemStack.class)));
        }
    }
}
