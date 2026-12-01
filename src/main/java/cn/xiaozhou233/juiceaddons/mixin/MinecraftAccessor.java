package cn.xiaozhou233.juiceaddons.mixin;

import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.yggdrasil.ProfileResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.concurrent.CompletableFuture;

/**
 * Exposes {@link Minecraft#startUseItem()}, which is private in 26.2, and the
 * private session fields replaced by the account switcher.
 * <p>
 * The replacement fields are {@code final} in vanilla, so every setter needs
 * {@link Mutable}; Mixin strips {@code ACC_FINAL} from the target field when the
 * accessor is decorated this way. Calling {@code startUseItem} reproduces exactly
 * what a right click does, including the {@code hitResult} / hand checks and the
 * swing packet.
 */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Invoker("startUseItem")
    void juiceaddons$startUseItem();

    @Mutable
    @Accessor("user")
    void juiceaddons$setUser(User user);

    @Mutable
    @Accessor("profileFuture")
    void juiceaddons$setProfileFuture(CompletableFuture<ProfileResult> future);

    @Mutable
    @Accessor("userApiService")
    void juiceaddons$setUserApiService(UserApiService service);

    @Mutable
    @Accessor("userPropertiesFuture")
    void juiceaddons$setUserPropertiesFuture(
            CompletableFuture<UserApiService.UserProperties> future);

    @Mutable
    @Accessor("profileKeyPairManager")
    void juiceaddons$setProfileKeyPairManager(ProfileKeyPairManager manager);
}
