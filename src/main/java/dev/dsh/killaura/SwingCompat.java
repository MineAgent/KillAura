// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package dev.dsh.killaura;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Performs the swing that 26.3's {@code MultiPlayerGameMode#attack} no longer does, without
 * requiring its three-argument {@code Player#swing} overload on 26.2.
 *
 * <p>26.2 already swings inside {@code attack} and has only
 * {@code swing(InteractionHand)}. 26.3 skips that swing and adds
 * {@code swing(InteractionHand, SwingAnimation, boolean)} plus
 * {@code ItemStack#getAttackAnimation()}. Both the newer overload and its argument type are
 * looked up reflectively, so loading this class on 26.2 never resolves a 26.3-only member.</p>
 */
final class SwingCompat {
    private static final Logger LOG = LoggerFactory.getLogger("Kill Aura");
    private static final Method THREE_ARG_SWING = findSwing(true);
    private static final Method ONE_ARG_SWING = findOneArgSwing();
    private static final Method ATTACK_ANIMATION = findAttackAnimation();
    private static final AtomicBoolean WARNED = new AtomicBoolean();

    private SwingCompat() {
    }

    /** Swings the main hand once, using the form the running Minecraft version provides. */
    static void swing(Player player) {
        if (THREE_ARG_SWING != null && ATTACK_ANIMATION != null) {
            try {
                Object animation = ATTACK_ANIMATION.invoke(player.getMainHandItem());
                THREE_ARG_SWING.invoke(player, InteractionHand.MAIN_HAND, animation, false);
                return;
            } catch (ReflectiveOperationException | RuntimeException e) {
                warnOnce("26.3 swing failed; the attack still lands but has no swing animation", e);
                return;
            }
        }

        if (ONE_ARG_SWING == null) {
            warnOnce("no supported Player#swing method; attacks still land without a swing", null);
            return;
        }

        try {
            ONE_ARG_SWING.invoke(player, InteractionHand.MAIN_HAND);
        } catch (ReflectiveOperationException | RuntimeException e) {
            warnOnce("26.2 swing failed; the attack still lands but has no swing animation", e);
        }
    }

    private static Method findSwing(boolean threeArgs) {
        try {
            for (Method method : Player.class.getMethods()) {
                if (!method.getName().equals("swing")) {
                    continue;
                }
                Class<?>[] parameters = method.getParameterTypes();
                if (threeArgs
                        && parameters.length == 3
                        && parameters[0] == InteractionHand.class
                        && parameters[2] == boolean.class) {
                    return method;
                }
            }
        } catch (LinkageError | RuntimeException e) {
            LOG.debug("could not inspect Player#swing", e);
        }
        return null;
    }

    private static Method findOneArgSwing() {
        try {
            return Player.class.getMethod("swing", InteractionHand.class);
        } catch (NoSuchMethodException | LinkageError | RuntimeException e) {
            return null;
        }
    }

    private static Method findAttackAnimation() {
        if (THREE_ARG_SWING == null) {
            return null;
        }
        try {
            return net.minecraft.world.item.ItemStack.class.getMethod("getAttackAnimation");
        } catch (NoSuchMethodException | LinkageError | RuntimeException e) {
            LOG.warn("26.3 swing exists but ItemStack#getAttackAnimation is unavailable", e);
            return null;
        }
    }

    private static void warnOnce(String message, Throwable cause) {
        if (WARNED.compareAndSet(false, true)) {
            if (cause == null) {
                LOG.warn(message);
            } else {
                if (cause instanceof InvocationTargetException && cause.getCause() != null) {
                    cause = cause.getCause();
                }
                LOG.warn(message, cause);
            }
        }
    }
}
