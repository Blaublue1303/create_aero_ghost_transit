package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.List;
import java.util.Set;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import net.neoforged.fml.loading.LoadingModList;

/**
 * Applies the AAL mixins only if Automated Logistics is installed, and checks after applying that both hooks really
 * landed in AAL's code ({@link #unloadedTickHooked()}, {@link #resultHooked()}). Injectors are optional
 * ({@code defaultRequire: 0}), so a renamed AAL method never stops the game; the mod then switches itself off.
 */
public final class AalMixinPlugin implements IMixinConfigPlugin {
    public static final String AAL_MOD_ID = "create_aeronautics_automated_logistics";
    private static final String SERVICE = "net.sprocketgames.create_aeronautics_automated_logistics.service.VehicleRoutePlaybackService";

    private static volatile boolean aalPresent;
    private static volatile boolean unloadedTickHooked;
    private static volatile boolean resultHooked;

    @Override
    public void onLoad(String mixinPackage) {
        try {
            aalPresent = LoadingModList.get().getModFileById(AAL_MOD_ID) != null;
        } catch (Throwable t) {
            aalPresent = false;
        }
    }

    public static boolean aalPresent() {
        return aalPresent;
    }

    public static boolean unloadedTickHooked() {
        return unloadedTickHooked;
    }

    public static boolean resultHooked() {
        return resultHooked;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return aalPresent;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (!SERVICE.equals(targetClassName) || !mixinClassName.endsWith("PlaybackServiceMixin")) {
            return;
        }
        unloadedTickHooked = calls(targetClass, "tickUnloadedTransit", "beforeUnloadedTransit");
        resultHooked = calls(targetClass, "tryMaterializeUnloadedShip", "rememberResult");
    }

    /** True if the method {@code methodName} of the class calls a method whose name contains {@code handlerPart}. */
    static boolean calls(ClassNode classNode, String methodName, String handlerPart) {
        for (MethodNode method : classNode.methods) {
            if (!method.name.equals(methodName)) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.name.contains(handlerPart)) {
                    return true;
                }
            }
        }
        return false;
    }
}
