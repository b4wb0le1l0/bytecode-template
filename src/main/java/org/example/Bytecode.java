package org.example;

import java.lang.classfile.ClassFile;
import java.lang.classfile.Instruction;
import java.lang.classfile.instruction.*;
import java.util.ArrayList;
import java.util.List;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import static org.objectweb.asm.Opcodes.*;

class Bytecode {
    String name;
    String parent;
    boolean isInterface;
    int fields;
    int a, b, c;
    final List<String> interfaces = new ArrayList<>();
    final List<Method> methods = new ArrayList<>();

    record Method(String signature, int access) {}

    private void addMethod(String name, String descriptor, int access) {
        if (name.startsWith("<") || (access & (ACC_STATIC | ACC_PRIVATE | ACC_SYNTHETIC | ACC_BRIDGE)) != 0) {
            return;
        }
        // A covariant override can have a different return type.
        String parameters = descriptor.substring(0, descriptor.indexOf(')') + 1);
        methods.add(new Method(name + parameters, access));
    }

    static Bytecode asm(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        Bytecode result = new Bytecode();
        result.name = node.name;
        result.parent = node.superName;
        result.interfaces.addAll(node.interfaces);
        result.isInterface = (node.access & ACC_INTERFACE) != 0;
        result.fields = node.fields.size();

        for (var method : node.methods) {
            result.addMethod(method.name, method.desc, method.access);
            for (var instruction : method.instructions) {
                int op = instruction.getOpcode();
                if (op >= ISTORE && op <= ASTORE) result.a++;
                if (op >= INVOKEVIRTUAL && op <= INVOKEDYNAMIC) result.b++;
                if ((op >= IFEQ && op <= IF_ACMPNE) || op == IFNULL || op == IFNONNULL
                        || op == TABLESWITCH || op == LOOKUPSWITCH) result.c++;
            }
        }
        return result;
    }

    static Bytecode jdk(byte[] bytes) {
        var model = ClassFile.of().parse(bytes);
        Bytecode result = new Bytecode();
        result.name = model.thisClass().asInternalName();
        result.parent = model.superclass().map(entry -> entry.asInternalName()).orElse(null);
        for (var entry : model.interfaces()) result.interfaces.add(entry.asInternalName());
        result.isInterface = (model.flags().flagsMask() & ACC_INTERFACE) != 0;
        result.fields = model.fields().size();

        for (var method : model.methods()) {
            result.addMethod(method.methodName().stringValue(), method.methodType().stringValue(),
                    method.flags().flagsMask());
            if (method.code().isEmpty()) continue;
            for (var element : method.code().get()) {
                if (!(element instanceof Instruction instruction)) continue;
                if (instruction instanceof StoreInstruction) result.a++;
                if (instruction instanceof InvokeInstruction || instruction instanceof InvokeDynamicInstruction) result.b++;
                if (instruction.opcode().name().startsWith("IF")
                        || instruction instanceof TableSwitchInstruction
                        || instruction instanceof LookupSwitchInstruction) result.c++;
            }
        }
        return result;
    }
}
