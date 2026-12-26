package com.termux.app;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Follows the app's compiled code from its entry points and tells what none of them reaches.
 *
 * <p>A method is reached when a reached method calls it, when it overrides one that is called on a
 * type something creates, or when it overrides a library's (Android's, another module's), which may
 * call it at any time. A field counts once reached code reads it.
 */
final class CodeReach {

    private static final int API = Opcodes.ASM9;
    private static final String KEEP = "Landroidx/annotation/Keep;";
    private static final String FRAGMENT = "androidx/fragment/app/Fragment";
    private static final String FOR_TESTS = "Landroidx/annotation/VisibleForTesting;";

    private static final class Node {
        String name, superName;
        /** Its source file by class name, as {@code com.termux.app.TermuxActivity}; empty when it has none. */
        String source = "";
        String[] interfaces = {};
        int access;
        boolean ofApp, forTests, keep, reached, created;
        final Map<String, Method> methods = new LinkedHashMap<>();
        final Map<String, Field> fields = new LinkedHashMap<>();
        final List<Node> subtypes = new ArrayList<>();
    }

    private static final class Method {
        Node owner;
        String name, descriptor;
        int access;
        boolean forTests, keep, reached;
        final List<Runnable> uses = new ArrayList<>();

        String key() { return name + descriptor; }
        boolean is(int flag) { return (access & flag) != 0; }
        boolean isForTests() { return forTests || name.endsWith("ForTest") || name.endsWith("ForTesting"); }
    }

    private static final class Field {
        Node owner;
        String name;
        int access;
        /** Its value is copied to where it is used, so no read of it is left to see. */
        boolean copied;
        boolean forTests, read;
    }

    private final Map<String, Node> mNodes = new HashMap<>();
    private final Set<String> mCalled = new HashSet<>();
    private final ArrayDeque<Method> mQueue = new ArrayDeque<>();

    /** Adds one compiled class of the app. */
    void add(InputStream compiled) throws IOException {
        Node node = read(compiled, true);
        mNodes.put(node.name, node);
    }

    /**
     * Follows the code from its entry points.
     *
     * @param made  classes Android or a library makes by name. Their constructors run, and what they
     *              override; their other methods need a caller. Every fragment is one: Settings and
     *              Android make those by name.
     * @param whole source files whose classes are used in ways the compiled code does not show (native
     *              code calls them by name): all their methods and fields count as used, as do those
     *              of a class with {@code @Keep} that is not in {@code made}: there it keeps the name.
     */
    void follow(Set<String> made, Set<String> whole) {
        List<Node> app = new ArrayList<>(mNodes.values());
        for (Node node : app) {
            for (Node above : parents(node)) above.subtypes.add(node);
        }
        for (Node node : app) {
            boolean byName = made.contains(plain(node.name)) || descends(node, FRAGMENT);
            boolean all = whole.contains(node.source) || node.keep && !byName;
            if (all || byName) createByClass(node);
            for (Method method : node.methods.values()) if (all || method.keep) {
                if (method.is(Opcodes.ACC_STATIC) || method.name.startsWith("<")) reach(method);
                else callVirtual(node.name, method.key());
            }
            if (all) for (Field field : node.fields.values()) field.read = true;
        }
        run();
        // What a test's own hook needs, in a class the app does use, is in use with it.
        boolean more = true;
        while (more) {
            more = false;
            for (Node node : app) {
                if (!node.reached) continue;
                for (Method method : node.methods.values()) if (method.isForTests() && !method.reached) {
                    reach(method);
                    more = true;
                }
            }
            run();
        }
    }

    private void run() {
        while (!mQueue.isEmpty()) for (Runnable use : mQueue.poll().uses) use.run();
    }

    /**
     * What was not reached in the classes of these source files: a class, or else its methods and
     * fields, by name. Left out are what tests may use ({@code @VisibleForTesting}, a name ending in
     * ForTest: that such a method lost its last caller in the app is not seen), an override (the
     * method it overrides is named instead), anonymous classes, what the compiler or a habit adds
     * (enum helpers, constructors that take nothing or an AttributeSet), and constants whose value the
     * compiler copies to where it is used, with the classes that hold nothing else.
     */
    Set<String> unreached(Set<String> sources) {
        Set<String> names = new TreeSet<>();
        Set<String> around = new HashSet<>();
        for (Node node : mNodes.values()) if (node != null && node.ofApp && node.reached)
            for (int i = node.name.lastIndexOf('$'); i > 0; i = node.name.lastIndexOf('$', i - 1))
                around.add(node.name.substring(0, i));
        for (Node node : mNodes.values()) {
            if (node == null || !node.ofApp || !sources.contains(node.source)) continue;
            if (node.forTests || node.name.matches(".*\\$\\d.*")) continue;
            if (!node.reached) {
                if (holdsOnlyConstants(node) || around.contains(node.name)) continue;
                int nested = node.name.lastIndexOf('$');
                Node outer = nested < 0 ? null : mNodes.get(node.name.substring(0, nested));
                if (outer == null || outer.reached || around.contains(outer.name)) names.add(plain(node.name));
                continue;
            }
            for (Method method : node.methods.values()) if (!method.reached && counts(method)) {
                List<String> takes = new ArrayList<>();
                for (Type type : Type.getArgumentTypes(method.descriptor)) {
                    String name = type.getClassName();
                    takes.add(name.substring(Math.max(name.lastIndexOf('.'), name.lastIndexOf('$')) + 1));
                }
                names.add(plain(node.name) + "." + (method.name.equals("<init>") ? "new" : method.name)
                    + "(" + String.join(", ", takes) + ")");
            }
            for (Field field : node.fields.values()) {
                if (!field.read && !field.copied && !field.forTests && !field.name.equals("CREATOR")
                    && (field.access & (Opcodes.ACC_SYNTHETIC | Opcodes.ACC_ENUM)) == 0)
                    names.add(plain(node.name) + "." + field.name);
            }
        }
        return names;
    }

    private boolean counts(Method method) {
        if (method.isForTests() || method.is(Opcodes.ACC_SYNTHETIC) || method.name.equals("<clinit>")) return false;
        boolean ofEnum = (method.owner.access & Opcodes.ACC_ENUM) != 0;
        if (method.name.equals("<init>")) return !ofEnum && !method.descriptor.equals("()V")
            && !method.descriptor.contains("Landroid/util/AttributeSet;");
        if (ofEnum && (method.name.equals("values") || method.name.equals("valueOf"))) return false;
        for (Node above : parents(method.owner)) if (find(above, method.key()) != null) return false;
        return true;
    }

    private static boolean holdsOnlyConstants(Node node) {
        if ((node.access & Opcodes.ACC_ANNOTATION) != 0) return true;
        for (Method method : node.methods.values()) if (!method.name.startsWith("<")) return false;
        for (Field field : node.fields.values()) if (!field.copied) return false;
        return !node.fields.isEmpty();
    }

    private boolean descends(Node node, String from) {
        for (Node at = node; at != null; at = node(at.superName)) if (at.name.equals(from)) return true;
        return false;
    }

    private static String plain(String internalName) {
        return internalName.replace('/', '.').replace('$', '.');
    }

    // ---- Reaching ----

    private void reach(Method method) {
        if (method == null || !method.owner.ofApp || method.reached) return;
        method.reached = true;
        reach(method.owner);
        mQueue.add(method);
    }

    private void reach(Node node) {
        if (node == null || !node.ofApp || node.reached) return;
        node.reached = true;
        reach(node.methods.get("<clinit>()V"));
        for (Node above : parents(node)) reach(above);
    }

    /** An object of this class exists from here on: what is called on its types now runs its code. */
    private void create(Node node) {
        if (node == null || !node.ofApp || node.created) return;
        node.created = true;
        reach(node);
        for (Node type : appTypes(node, new LinkedHashSet<>())) {
            for (Method method : new ArrayList<>(type.methods.values())) {
                if (method.is(Opcodes.ACC_STATIC) || method.is(Opcodes.ACC_PRIVATE) || method.name.startsWith("<"))
                    continue;
                if (calledOn(node, method.key()) || overridesLibrary(node, method.key())) reach(find(node, method.key()));
            }
        }
    }

    /** The app's own classes and interfaces this one is, itself first. */
    private Set<Node> appTypes(Node node, Set<Node> types) {
        if (node.ofApp && types.add(node)) for (Node above : parents(node)) appTypes(above, types);
        return types;
    }

    /** The class itself is handed on: whoever takes it may make objects of it. */
    private void createByClass(Node node) {
        if (node == null || !node.ofApp) return;
        reach(node);
        if ((node.access & (Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT | Opcodes.ACC_ENUM)) != 0) return;
        create(node);
        for (Method method : node.methods.values()) if (method.name.equals("<init>")) reach(method);
    }

    private void callVirtual(String owner, String key) {
        Node node = node(owner);
        reach(find(node, key));
        if (node != null && mCalled.add(owner + "." + key)) reachOverrides(node, key, new HashSet<>());
    }

    private void reachOverrides(Node node, String key, Set<Node> seen) {
        for (Node sub : node.subtypes) {
            if (!seen.add(sub) || !hasObjects(sub)) continue;
            Method own = sub.methods.get(key);
            if (own != null) reach(own);
            else if (sub.created) reach(find(sub, key));
            reachOverrides(sub, key, seen);
        }
    }

    private static boolean hasObjects(Node node) {
        if (node.created) return true;
        for (Node sub : node.subtypes) if (hasObjects(sub)) return true;
        return false;
    }

    private boolean calledOn(Node node, String key) {
        if (mCalled.contains(node.name + "." + key)) return true;
        for (Node above : parents(node)) if (calledOn(above, key)) return true;
        return false;
    }

    private boolean overridesLibrary(Node node, String key) {
        for (Node above : parents(node)) {
            if (!above.ofApp && above.methods.containsKey(key) || overridesLibrary(above, key)) return true;
        }
        return false;
    }

    // ---- Classes ----

    private List<Node> parents(Node node) {
        List<Node> parents = new ArrayList<>();
        Node above = node(node.superName);
        if (above != null) parents.add(above);
        for (String name : node.interfaces) if ((above = node(name)) != null) parents.add(above);
        return parents;
    }

    private Method find(Node node, String key) {
        if (node == null) return null;
        Method method = node.methods.get(key);
        if (method != null) return method;
        for (Node above : parents(node)) if ((method = find(above, key)) != null) return method;
        return null;
    }

    private Field findField(Node node, String name) {
        if (node == null) return null;
        Field field = node.fields.get(name);
        if (field != null) return field;
        for (Node above : parents(node)) if ((field = findField(above, name)) != null) return field;
        return null;
    }

    /** The app's class of this name, or a library's from the test's class path; null when neither has it. */
    private Node node(String name) {
        if (name == null || name.startsWith("[")) return null;
        if (mNodes.containsKey(name)) return mNodes.get(name);
        Node node = null;
        try (InputStream in = ClassLoader.getSystemResourceAsStream(name + ".class")) {
            if (in != null) node = read(in, false);
        } catch (IOException e) {
            throw new AssertionError(name, e);
        }
        mNodes.put(name, node);
        return node;
    }

    private Node read(InputStream in, boolean ofApp) throws IOException {
        Node node = new Node();
        node.ofApp = ofApp;
        new ClassReader(in).accept(new ClassVisitor(API) {
            @Override public void visit(int version, int access, String name, String signature,
                                        String superName, String[] interfaces) {
                node.name = name;
                node.access = access;
                node.superName = superName;
                if (interfaces != null) node.interfaces = interfaces;
            }

            @Override public void visitSource(String file, String debug) {
                if (file != null) node.source = plain(node.name.substring(0, node.name.lastIndexOf('/') + 1))
                    + file.replaceAll("\\.\\w+$", "");
            }

            @Override public AnnotationVisitor visitAnnotation(String type, boolean visible) {
                node.keep |= type.equals(KEEP);
                node.forTests |= type.equals(FOR_TESTS);
                return null;
            }

            @Override public FieldVisitor visitField(int access, String name, String type, String signature, Object value) {
                Field field = new Field();
                field.owner = node;
                field.name = name;
                field.access = access;
                field.copied = value != null;
                node.fields.put(name, field);
                return new FieldVisitor(API) {
                    @Override public AnnotationVisitor visitAnnotation(String type, boolean visible) {
                        field.forTests |= type.equals(FOR_TESTS) || type.equals(KEEP);
                        return null;
                    }
                };
            }

            @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                                                       String signature, String[] exceptions) {
                Method method = new Method();
                method.owner = node;
                method.name = name;
                method.descriptor = descriptor;
                method.access = access;
                node.methods.put(method.key(), method);
                return ofApp ? new Uses(method) : null;
            }
        }, ofApp ? ClassReader.SKIP_FRAMES : ClassReader.SKIP_CODE);
        return node;
    }

    /** Collects what a method uses, to follow once the method itself is reached. */
    private final class Uses extends MethodVisitor {
        private final Method mMethod;

        Uses(Method method) {
            super(API);
            mMethod = method;
            for (Type type : Type.getArgumentTypes(method.descriptor)) type(type);
            type(Type.getReturnType(method.descriptor));
        }

        private void type(Type type) {
            Type of = type.getSort() == Type.ARRAY ? type.getElementType() : type;
            if (of.getSort() == Type.OBJECT) mMethod.uses.add(() -> reach(node(of.getInternalName())));
        }

        private void call(int opcode, String owner, String key) {
            boolean exact = opcode == Opcodes.INVOKESTATIC || opcode == Opcodes.INVOKESPECIAL;
            mMethod.uses.add(exact ? () -> reach(find(node(owner), key)) : () -> callVirtual(owner, key));
        }

        @Override public AnnotationVisitor visitAnnotation(String type, boolean visible) {
            mMethod.keep |= type.equals(KEEP);
            mMethod.forTests |= type.equals(FOR_TESTS);
            return null;
        }

        @Override public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean itf) {
            call(opcode, owner, name + descriptor);
        }

        @Override public void visitFieldInsn(int opcode, String owner, String name, String descriptor) {
            boolean reads = opcode == Opcodes.GETFIELD || opcode == Opcodes.GETSTATIC;
            mMethod.uses.add(() -> {
                Field field = findField(node(owner), name);
                if (field == null) return;
                field.read |= reads;
                reach(field.owner);
            });
        }

        @Override public void visitTypeInsn(int opcode, String type) {
            if (opcode == Opcodes.NEW) mMethod.uses.add(() -> create(node(type)));
            else type(Type.getObjectType(type));
        }

        @Override public void visitLdcInsn(Object value) {
            if (!(value instanceof Type) || ((Type) value).getSort() != Type.OBJECT) return;
            mMethod.uses.add(() -> createByClass(node(((Type) value).getInternalName())));
        }

        @Override public void visitTryCatchBlock(Label start, Label end, Label handler, String type) {
            if (type != null) type(Type.getObjectType(type));
        }

        @Override public void visitInvokeDynamicInsn(String name, String descriptor, Handle factory, Object... arguments) {
            // The object a lambda makes is of this interface, with its default methods.
            Type made = Type.getReturnType(descriptor);
            if (made.getSort() == Type.OBJECT) mMethod.uses.add(() -> create(node(made.getInternalName())));
            for (Object argument : arguments) {
                if (!(argument instanceof Handle)) continue;
                Handle handle = (Handle) argument;
                String key = handle.getName() + handle.getDesc();
                if (handle.getTag() == Opcodes.H_NEWINVOKESPECIAL) visitTypeInsn(Opcodes.NEW, handle.getOwner());
                boolean virtual = handle.getTag() == Opcodes.H_INVOKEVIRTUAL || handle.getTag() == Opcodes.H_INVOKEINTERFACE;
                call(virtual ? Opcodes.INVOKEVIRTUAL : Opcodes.INVOKESTATIC, handle.getOwner(), key);
            }
        }
    }
}
