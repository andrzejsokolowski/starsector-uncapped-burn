package uncappedburn;

import com.fs.starfarer.api.combat.StatBonus;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Calls public game methods that are not part of the modding API, by name.
 *
 * The game's own classes get new scrambled names with game updates, but their method names stay, so
 * this mod never names a game class. Starsector refuses java.lang.reflect to any mod class that names
 * it, so the reflection classes are fetched from the boot loader and driven through method handles
 * (the same way Event Logger - Renewed and Omega Core Everywhere do it).
 */
final class Reflect {

    private static final MethodHandle GET_METHOD;
    private static final MethodHandle GET_METHODS;
    private static final MethodHandle METHOD_NAME;
    private static final MethodHandle INVOKE;
    private static final MethodHandle METHOD_ACCESSIBLE;

    static {
        try {
            ClassLoader boot = Class.class.getClassLoader();
            Class<?> method = Class.forName("java.lang.reflect.Method", false, boot);
            Class<?> methodArray = Class.forName("[Ljava.lang.reflect.Method;", false, boot);
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            GET_METHOD = lookup.findVirtual(Class.class, "getMethod",
                    MethodType.methodType(method, String.class, Class[].class));
            GET_METHODS = lookup.findVirtual(Class.class, "getMethods", MethodType.methodType(methodArray));
            METHOD_NAME = lookup.findVirtual(method, "getName", MethodType.methodType(String.class));
            INVOKE = lookup.findVirtual(method, "invoke",
                    MethodType.methodType(Object.class, Object.class, Object[].class));
            METHOD_ACCESSIBLE = lookup.findVirtual(method, "setAccessible",
                    MethodType.methodType(void.class, boolean.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Uncapped Burn cannot reach the game's classes", e);
        }
    }

    private static final Object MISSING = new Object();
    /** Per class and name: the method, or MISSING. Looked up once, since this runs every frame. */
    private static final Map<Class<?>, Map<String, Object>> METHODS = new ConcurrentHashMap<>();
    /** Per class: the names of all its public methods, whatever their arguments. */
    private static final Map<Class<?>, Set<String>> NAMES = new ConcurrentHashMap<>();
    /** Per class: getTravelSpeedBonus as a direct handle, or MISSING. Called for many fleets a frame. */
    private static final Map<Class<?>, Object> TRAVEL_BONUS = new ConcurrentHashMap<>();

    private Reflect() {}

    /** True when the object has a public method WITHOUT arguments by that name. */
    static boolean has(Object target, String name) {
        return target != null && hasNoArg(target.getClass(), name);
    }

    /** True when the class has a public method without arguments by that name. */
    static boolean hasNoArg(Class<?> type, String name) {
        return method(type, name) != MISSING;
    }

    /** True when the class has a public method by that name, with any arguments. */
    static boolean hasNamed(Class<?> type, String name) {
        return NAMES.computeIfAbsent(type, Reflect::publicNames).contains(name);
    }

    private static Set<String> publicNames(Class<?> type) {
        Set<String> names = new HashSet<>();
        try {
            for (Object m : (Object[]) GET_METHODS.invoke(type)) names.add((String) METHOD_NAME.invoke(m));
        } catch (Throwable t) {
            // A class the game will not let us open: no names.
        }
        return names;
    }

    /** Calls a public method without arguments, or returns null if the object has none by that name. */
    static Object call(Object target, String name) {
        if (target == null) return null;
        Object method = method(target.getClass(), name);
        if (method == MISSING) return null;
        try {
            return INVOKE.invoke(method, target, new Object[0]);
        } catch (Throwable t) {
            throw new IllegalStateException("Calling " + name + " failed", t);
        }
    }

    /** The children of a game UI panel, or an empty list. */
    static List<?> children(Object panel) {
        Object list = call(panel, "getChildrenCopy");
        return list instanceof List ? (List<?>) list : Collections.emptyList();
    }

    /**
     * The travel speed bonus of a person's stats (CharacterStats.getTravelSpeedBonus). The game
     * multiplies a fleet's top speed by its commander's bonus after cutting the burn level at 20.
     * Null if the game has no such method.
     */
    static StatBonus travelSpeedBonus(Object characterStats) {
        if (characterStats == null) return null;
        Object handle = TRAVEL_BONUS.computeIfAbsent(characterStats.getClass(), Reflect::findTravelBonus);
        if (handle == MISSING) return null;
        try {
            return (StatBonus) ((MethodHandle) handle).invoke(characterStats);
        } catch (Throwable t) {
            throw new IllegalStateException("Reading the travel speed bonus failed", t);
        }
    }

    private static Object findTravelBonus(Class<?> type) {
        try {
            return MethodHandles.publicLookup().findVirtual(type, "getTravelSpeedBonus",
                    MethodType.methodType(StatBonus.class));
        } catch (Throwable t) {
            return MISSING;
        }
    }

    private static Object method(Class<?> type, String name) {
        return METHODS.computeIfAbsent(type, c -> new ConcurrentHashMap<>())
                .computeIfAbsent(name, n -> find(type, n));
    }

    private static Object find(Class<?> type, String name) {
        try {
            Object method = GET_METHOD.invoke(type, name, new Class<?>[0]);
            METHOD_ACCESSIBLE.invoke(method, true);
            return method;
        } catch (Throwable t) {
            // NoSuchMethodException, or a class the game will not let us open: treat as absent.
            return MISSING;
        }
    }
}
