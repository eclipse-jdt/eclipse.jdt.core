/*******************************************************************************
 * Copyright (c) 2026 Akshay Pal and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Akshay Pal - initial implementation
 *******************************************************************************/
package org.eclipse.jdt.core.tests.compiler.regression;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import junit.framework.Test;
import org.eclipse.jdt.core.ToolFactory;
import org.eclipse.jdt.core.util.ClassFileBytesDisassembler;
import org.eclipse.jdt.internal.compiler.classfmt.ClassFileConstants;

/**
 * Regression tests for class file disassembly with and without constant pool indexes.
 */
@SuppressWarnings({ "rawtypes" })
public class ClassFileDisassemblerTest extends AbstractRegressionTest {

	public static Test suite() {
		return buildMinimalComplianceTestSuite(testClass(), FIRST_SUPPORTED_JAVA_VERSION);
	}
	public static Class testClass() {
		return ClassFileDisassemblerTest.class;
	}

	public ClassFileDisassemblerTest(String name) {
		super(name);
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 */
	public void testDisassemblyWithoutConstantPoolIndexes() throws Exception {
		String source =
			"public class X {\n" +
			"    int value;\n" +
			"    public int add(int a, int b) {\n" +
			"        return a + b;\n" +
			"    }\n" +
			"}";

		byte[] bytes = compileDisassemblyClass(source);
		String indexed = disassembleForTest(bytes, ClassFileBytesDisassembler.DETAILED);
		String indexFree = disassembleForTest(bytes,
				ClassFileBytesDisassembler.DETAILED | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

		assertDisassemblyMatches(indexed, "// Field descriptor #\\d+ I\n");
		assertDisassemblyMatches(indexed, "// Method descriptor #\\d+ \\(II\\)I\n");

		assertTrue(indexFree.contains("// Field descriptor I\n"));
		assertTrue(indexFree.contains("// Method descriptor (II)I\n"));

		assertFalse(indexFree.contains("// Field descriptor #"));
		assertFalse(indexFree.contains("// Method descriptor #"));

		assertTrue(indexFree.contains("// Stack: 2, Locals: 3"));
		assertTrue(indexFree.contains("iadd"));
		assertTrue(indexFree.contains("ireturn"));
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 */
	public void testFieldAccessWithoutConstantPoolIndexes() throws Exception {
		String source =
			"public class X {\n" +
			"    int value;\n" +
			"    static int shared;\n" +
			"    public void set(int x) {\n" +
			"        this.value = x;\n" +
			"        shared = x;\n" +
			"    }\n" +
			"    public int get() {\n" +
			"        return this.value + shared;\n" +
			"    }\n" +
			"}";

		byte[] bytes = compileDisassemblyClass(source);
		String indexed = disassembleForTest(bytes, ClassFileBytesDisassembler.DETAILED);
		String indexFree = disassembleForTest(bytes,
				ClassFileBytesDisassembler.DETAILED | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

		assertTrue(indexed.matches("(?s).*putfield X\\.value : int \\[\\d+\\]\n.*"));
		assertTrue(indexed.matches("(?s).*putstatic X\\.shared : int \\[\\d+\\]\n.*"));
		assertTrue(indexed.matches("(?s).*getfield X\\.value : int \\[\\d+\\]\n.*"));
		assertTrue(indexed.matches("(?s).*getstatic X\\.shared : int \\[\\d+\\]\n.*"));

		assertTrue(indexFree.contains("putfield X.value : int\n"));
		assertTrue(indexFree.contains("putstatic X.shared : int\n"));
		assertTrue(indexFree.contains("getfield X.value : int\n"));
		assertTrue(indexFree.contains("getstatic X.shared : int\n"));
		assertFalse(indexFree.contains("putfield X.value : int ["));
		assertFalse(indexFree.contains("putstatic X.shared : int ["));
		assertFalse(indexFree.contains("getfield X.value : int ["));
		assertFalse(indexFree.contains("getstatic X.shared : int ["));
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 */
	public void testInvocationAndTypeInstructionsWithoutConstantPoolIndexes() throws Exception {
		String source =
			"public class X {\n" +
			"    static int twice(int i) { return i * 2; }\n" +
			"    public int run(Object value, java.util.List<?> list) {\n" +
			"        X x = new X();\n" +
			"        String s = (String) value;\n" +
			"        String[] strings = new String[2];\n" +
			"        int[][] matrix = new int[2][3];\n" +
			"        int[] ints = new int[2];\n" +
			"        return (value instanceof String\n" +
			"            ? twice(s.length()) + list.size() : 0)\n" +
			"            + x.hashCode() + strings.length\n" +
			"            + matrix.length + ints.length;\n" +
			"    }\n" +
			"}";

		byte[] bytes = compileDisassemblyClass(source);

		String indexed = disassembleForTest(bytes, ClassFileBytesDisassembler.DETAILED);

		String indexFree = disassembleForTest(bytes,
				ClassFileBytesDisassembler.DETAILED | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

		assertOpcodeWithoutIndex(indexed, indexFree, "new X", "");
		assertOpcodeWithoutIndex(indexed, indexFree, "invokespecial X()", "");
		assertOpcodeWithoutIndex(indexed, indexFree, "invokestatic X.twice(int) : int", "");

		assertOpcodeWithoutIndex(indexed, indexFree, "invokevirtual java.lang.String.length() : int", "");
		assertOpcodeWithoutIndex(indexed, indexFree, "invokeinterface java.util.List.size() : int", " [nargs: 1]");

		assertOpcodeWithoutIndex(indexed, indexFree, "checkcast java.lang.String", "");
		assertOpcodeWithoutIndex(indexed, indexFree, "instanceof java.lang.String", "");

		assertOpcodeWithoutIndex(indexed, indexFree, "anewarray java.lang.String", "");
		assertOpcodeWithoutIndex(indexed, indexFree, "multianewarray int[][]", "");

		assertTrue(indexed.contains("newarray int [10]"));
		assertTrue(indexFree.contains("newarray int [10]"));
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 */
	public void testConstantLoadingWithoutConstantPoolIndexes() throws Exception {
		String source =
			"public class X {\n" +
			"    int integer() { return 123456; }\n" +
			"    float floatingPoint() { return 1.25f; }\n" +
			"    long longValue() { return 1234567890123L; }\n" +
			"    double doubleValue() { return 3.5; }\n" +
			"    String string() { return \"hello\"; }\n" +
			"    Class<?> type() { return String.class; }\n" +
			"}";

		byte[] bytes = compileDisassemblyClass(source);

		String indexed = disassembleForTest(bytes, ClassFileBytesDisassembler.DETAILED);

		String indexFree = disassembleForTest(bytes,
				ClassFileBytesDisassembler.DETAILED | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

		assertOpcodeWithoutIndex(indexed, indexFree, "ldc <Integer 123456>", "");
		assertOpcodeWithoutIndex(indexed, indexFree, "ldc <Float 1.25>", "");

		assertOpcodeWithoutIndex(indexed, indexFree, "ldc <String \"hello\">", "");
		assertOpcodeWithoutIndex(indexed, indexFree, "ldc <Class java.lang.String>", "");

		assertOpcodeWithoutIndex(indexed, indexFree, "ldc2_w <Long 1234567890123>", "");
		assertOpcodeWithoutIndex(indexed, indexFree, "ldc2_w <Double 3.5>", "");
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 */
	public void testWideConstantLoadingWithoutConstantPoolIndexes() throws Exception {
		StringBuilder source = new StringBuilder(
				"public class X {\n" +
				"    static void accept(String value) {}\n" +
				"    public void loadConstants() {\n");

		for (int i = 0; i < 270; i++) {
			source.append("        accept(\"wide-")
					.append(i)
					.append("\");\n");
		}

		source.append("    }\n}");

		byte[] bytes = compileDisassemblyClass(source.toString());

		String indexed = disassembleForTest(bytes, ClassFileBytesDisassembler.DETAILED);

		String indexFree = disassembleForTest(bytes,
				ClassFileBytesDisassembler.DETAILED | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

		Matcher matcher = Pattern.compile(
				"(?m)^\\h*\\d+\\h+(ldc_w <String \"wide-\\d+\">) \\[\\d+\\]$")
				.matcher(indexed);

		assertTrue("Expected at least one ldc_w instruction", matcher.find());

		assertOpcodeWithoutIndex(indexed, indexFree, matcher.group(1), "");
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 */
	public void testAnnotationsWithoutConstantPoolIndexes() throws Exception {
		String source =
			"import java.lang.annotation.*;\n" +
			"enum XChoice { ONE }\n" +
			"@Retention(RetentionPolicy.RUNTIME)\n" +
			"@Target(ElementType.METHOD)\n" +
			"@interface XAnn {\n" +
			"    Class<?> clazz();\n" +
			"    XChoice choice();\n" +
			"}\n" +
			"@Retention(RetentionPolicy.RUNTIME)\n" +
			"@Target(ElementType.TYPE_USE)\n" +
			"@interface XTypeAnn {}\n" +
			"public class X {\n" +
			"    @XAnn(clazz = String.class, choice = XChoice.ONE)\n" +
			"    public void method(@XTypeAnn String value) {}\n" +
			"}";

		byte[] bytes = compileDisassemblyClass(source);

		String indexed = disassembleForTest(bytes, ClassFileBytesDisassembler.SYSTEM);

		String indexFree = disassembleForTest(bytes,
				ClassFileBytesDisassembler.SYSTEM | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

		assertDisassemblyMatches(indexed, "#\\d+ @XAnn\\(");
		assertDisassemblyMatches(indexed, "#\\d+ @XTypeAnn\\(");
		assertDisassemblyMatches(indexed, "#\\d+ clazz=");
		assertDisassemblyMatches(indexed, "#\\d+ choice=");
		assertDisassemblyMatches(indexed, "enum type #\\d+\\.#\\d+");
		assertDisassemblyMatches(indexed, "#\\d+ class type");

		assertTrue(indexFree.contains("@XAnn("));
		assertTrue(indexFree.contains("@XTypeAnn("));
		assertTrue(indexFree.contains("clazz="));
		assertTrue(indexFree.contains("choice="));
		assertTrue(indexFree.contains("java.lang.String (class type)"));
		assertTrue(indexFree.contains("XChoice.ONE(enum type)"));

		assertTrue(indexed.contains("method parameter index = 0"));
		assertTrue(indexFree.contains("method parameter index = 0"));

		assertTrue(indexFree.contains("target type = 0x16 METHOD_FORMAL_PARAMETER"));

		assertNoNumericPoolHashes(indexFree);
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 */
	public void testNestedClassesWithoutConstantPoolIndexes() throws Exception {
		String source =
			"public class X {\n" +
			"    static class Member {}\n" +
			"    Object make() {\n" +
			"        return new Runnable() {\n" +
			"            public void run() {}\n" +
			"        };\n" +
			"    }\n" +
			"}";

		compileAndDeploy(source, "", "X", false);

		try {
			byte[] bytes = readDisassemblyClass("X$1");

			String indexed = disassembleForTest(bytes, ClassFileBytesDisassembler.DETAILED);

			String indexFree = disassembleForTest(bytes,
					ClassFileBytesDisassembler.DETAILED | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

			assertDisassemblyMatches(indexed, "inner class info: #\\d+ X\\$1");
			assertTrue(indexFree.contains("inner class info: X$1"));

			assertTrue(indexed.contains("inner name: #0"));
			assertTrue(indexFree.contains("inner name: <none>"));

			assertDisassemblyMatches(indexed, "Enclosing Method: #\\d+\\s+#\\d+ X\\.make\\(\\)Ljava/lang/Object;");

			assertTrue(indexFree.contains("Enclosing Method: X.make()Ljava/lang/Object;"));

			if (this.complianceLevel >= ClassFileConstants.JDK11) {
				assertDisassemblyMatches(indexed, "Nest Host: #\\d+ X");
				assertTrue(indexFree.contains("Nest Host: X"));

				byte[] host = readDisassemblyClass("X");

				String hostIndexFree = disassembleForTest(host,
						ClassFileBytesDisassembler.DETAILED | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

				assertTrue(hostIndexFree.contains("Nest Members:"));

				String members = hostIndexFree.substring(
						hostIndexFree.indexOf("Nest Members:"));

				assertTrue(members.contains("X$1"));
				assertTrue(members.contains("X$Member"));

				assertEquals(members.indexOf("X$Member"), members.lastIndexOf("X$Member"));

				assertNoNumericPoolHashes(hostIndexFree);
			}

			assertNoNumericPoolHashes(indexFree);
		} finally {
			removeTempClass("X");
		}
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 */
	public void testPermittedSubclassesWithoutConstantPoolIndexes() throws Exception {
		if (this.complianceLevel < ClassFileConstants.JDK17) {
			return;
		}

		String source =
			"public sealed class X permits X.First, X.Second {\n" +
			"    static final class First extends X {}\n" +
			"    static final class Second extends X {}\n" +
			"}";

		byte[] bytes = compileDisassemblyClass(source);

		String indexed = disassembleForTest(bytes, ClassFileBytesDisassembler.DETAILED);

		String indexFree = disassembleForTest(bytes,
				ClassFileBytesDisassembler.DETAILED | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

		assertTrue(indexed.contains("PermittedSubclasses:"));
		assertTrue(indexFree.contains("PermittedSubclasses:"));

		String indexedSubclasses = indexed.substring(
				indexed.indexOf("PermittedSubclasses:"));

		String subclasses = indexFree.substring(
				indexFree.indexOf("PermittedSubclasses:"));

		assertDisassemblyMatches(indexedSubclasses, "#\\d+ X\\$First");
		assertDisassemblyMatches(indexedSubclasses, "#\\d+ X\\$Second");

		assertTrue(subclasses.contains("X$First"));
		assertTrue(subclasses.contains("X$Second"));

		assertEquals(subclasses.indexOf("X$First"), subclasses.lastIndexOf("X$First"));

		assertEquals(subclasses.indexOf("X$Second"), subclasses.lastIndexOf("X$Second"));

		assertNoNumericPoolHashes(indexFree);
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 */
	public void testBootstrapMethodsWithoutConstantPoolIndexes() throws Exception {
		String source =
			"interface XFunction {\n" +
			"    int run(java.util.List<?> list);\n" +
			"}\n" +
			"public class X {\n" +
			"    static int twice(int i) { return i * 2; }\n" +
			"    static java.util.function.IntUnaryOperator factory() {\n" +
			"        return X::twice;\n" +
			"    }\n" +
			"    static XFunction size() {\n" +
			"        return java.util.List::size;\n" +
			"    }\n" +
			"}";

		byte[] bytes = compileDisassemblyClass(source);

		String indexed = disassembleForTest(bytes, ClassFileBytesDisassembler.SYSTEM);

		String indexFree = disassembleForTest(bytes,
				ClassFileBytesDisassembler.SYSTEM | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

		assertTrue(indexed.contains("Constant pool:"));
		assertFalse(indexFree.contains("Constant pool:"));

		assertTrue(indexed.contains("Bootstrap methods:"));
		assertTrue(indexFree.contains("Bootstrap methods:"));

		Matcher invocation = Pattern.compile(
				"(?m)^\\h*\\d+\\h+(invokedynamic \\d+ applyAsInt\\(\\)"
				+ " : java\\.util\\.function\\.IntUnaryOperator)"
				+ " \\[\\d+\\]$")
				.matcher(indexed);

		assertTrue("Expected invokedynamic instruction", invocation.find());

		assertOpcodeWithoutIndex(indexed, indexFree, invocation.group(1), "");

		assertDisassemblyMatches(indexed, "\\d+ : #\\h*\\d+ invokestatic java/lang/invoke/LambdaMetafactory");

		assertDisassemblyMatches(indexFree, "\\d+ : invokestatic \\(6\\) java/lang/invoke/LambdaMetafactory");

		assertTrue(indexFree.contains("invokestatic (6) X.twice:(I)I"));

		assertTrue(indexFree.contains("invokeinterface (9) java/util/List.size:()I"));

		assertNoNumericPoolHashes(indexFree);
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/5950
	 */
	public void testAdvancedConstantsWithoutConstantPoolIndexes() throws Exception {
		byte[] bytes = createAdvancedConstantClass(false);

		String indexed = disassembleForTest(bytes, ClassFileBytesDisassembler.DETAILED);

		String indexFree = disassembleForTest(bytes,
				ClassFileBytesDisassembler.DETAILED | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES);

		// Regression for #5950.
		assertOpcodeWithoutIndex(indexed, indexFree, "ldc <MethodType (I)I>", "");
		assertOpcodeWithoutIndex(indexed, indexFree, "ldc_w <MethodType (I)I>", "");

		// Method handles previously displayed two constant pool indices.
		assertDisassemblyMatches(indexed, "ldc <MethodHandle 6 \\d+> \\[\\d+\\]");

		assertDisassemblyMatches(indexed, "ldc_w <MethodHandle 6 \\d+> \\[\\d+\\]");

		assertTrue(indexFree.contains("ldc <MethodHandle 6 java.lang.Math.abs(int) : int>\n"));

		assertTrue(indexFree.contains("ldc_w <MethodHandle 6 java.lang.Math.abs(int) : int>\n"));

		// Method handles referring to fields.
		assertDisassemblyMatches(indexed, "ldc <MethodHandle 2 \\d+> \\[\\d+\\]");

		assertTrue(indexFree.contains("ldc <MethodHandle 2 java.lang.Integer.MAX_VALUE : int>\n"));

		// Preserve bootstrap table indices and resolved dynamic constants.
		assertOpcodeWithoutIndex(indexed, indexFree, "ldc <Dynamic> 0 constant java.lang.String", "");
		assertOpcodeWithoutIndex(indexed, indexFree, "ldc <Dynamic> 1 castConstant java.lang.String", "");

		// Dynamic constants used as bootstrap arguments.
		assertTrue(indexFree.contains("<Dynamic> 0 constant Ljava/lang/String;"));

		assertNoNumericPoolHashes(indexFree);
	}

	/**
	 * https://github.com/eclipse-jdt/eclipse.jdt.core/issues/3916
	 */
	public void testReorderedConstantPoolProducesIdenticalDisassembly() throws Exception {
		byte[] original = createAdvancedConstantClass(false);
		byte[] reordered = createAdvancedConstantClass(true);

		for (int mode : new int[] {
				ClassFileBytesDisassembler.DETAILED,
				ClassFileBytesDisassembler.SYSTEM
		}) {
			String indexedOriginal = disassembleForTest(original, mode);
			String indexedReordered = disassembleForTest(reordered, mode);

			assertFalse("Expected different indexed disassembly", indexedOriginal.equals(indexedReordered));

			int indexFreeMode = mode | ClassFileBytesDisassembler.WITHOUT_CONSTANT_POOL_INDEXES;

			String indexFreeOriginal = disassembleForTest(original, indexFreeMode);

			String indexFreeReordered = disassembleForTest(reordered, indexFreeMode);

			assertEquals(indexFreeOriginal, indexFreeReordered);
		}
	}

	private byte[] readDisassemblyClass(String className) throws IOException {
		File classFile = new File(EVAL_DIRECTORY, className + ".class");
		return org.eclipse.jdt.internal.compiler.util.Util.getFileByteContent(classFile);
	}

	private byte[] compileDisassemblyClass(String source) throws IOException {
		compileAndDeploy(source, "", "X", false);

		try {
			return readDisassemblyClass("X");
		} finally {
			removeTempClass("X");
		}
	}

	private String disassembleForTest(byte[] classFileBytes, int mode) throws Exception {
		ClassFileBytesDisassembler disassembler =
				ToolFactory.createDefaultClassFileBytesDisassembler();

		String output = disassembler.disassemble(classFileBytes, "\n", mode);

		assertFalse("Unexpected class format exception:\n" + output,
				output.contains("Class Format Exception"));

		return output;
	}

	private void assertDisassemblyMatches(String output, String regex) {
		assertTrue("Missing pattern: " + regex + "\nDisassembly:\n" + output,
				Pattern.compile(regex).matcher(output).find());
	}

	private void assertOpcodeWithoutIndex(String indexed, String indexFree, String instruction, String suffix) {
		String prefix = "(?m)^\\h*\\d+\\h+"
				+ Pattern.quote(instruction);

		String indexedPattern = prefix + " \\[\\d+\\]"
				+ Pattern.quote(suffix) + "$";

		String indexFreePattern = prefix
				+ Pattern.quote(suffix) + "$";

		assertDisassemblyMatches(indexed, indexedPattern);
		assertDisassemblyMatches(indexFree, indexFreePattern);

		assertFalse("Constant pool index remains on " + instruction,
				Pattern.compile(indexedPattern).matcher(indexFree).find());
	}

	// The fixtures used with this assertion do not contain literal strings of the form #<number>.
	private void assertNoNumericPoolHashes(String output) {
		assertFalse("Unexpected constant pool reference:\n" + output,
				Pattern.compile("#\\h*\\d+").matcher(output).find());
	}

	private void writeUtf8(DataOutputStream out, String value) throws IOException {
		out.writeByte(1);
		out.writeUTF(value);
	}

	private void writePoolEntry(DataOutputStream out, int tag, int... values) throws IOException {
		out.writeByte(tag);
		for (int value : values) {
			out.writeShort(value);
		}
	}

	private void writeMethodHandle(DataOutputStream out, int kind, int reference) throws IOException {
		out.writeByte(15);
		out.writeByte(kind);
		out.writeShort(reference);
	}

	/**
	 * Creates a Java 17 class containing constants that cannot all be emitted
	 * directly from Java source. When reordered, only the constant pool slots
	 * of the MethodType and MethodHandle entries (and their bytecode operands)
	 * change.
	 */
	private byte[] createAdvancedConstantClass(boolean reorder) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		try (DataOutputStream out = new DataOutputStream(bytes)) {
			// Class file header: Java 17.
			out.writeInt(0xCAFEBABE);
			out.writeShort(0);
			out.writeShort(61);
			out.writeShort(45);

			int methodTypeIndex = reorder ? 17 : 11;
			int methodHandleIndex = reorder ? 11 : 17;

			// Constant pool.
			writeUtf8(out, "X"); // #1
			writePoolEntry(out, 7, 1); // #2
			writeUtf8(out, "java/lang/Object"); // #3
			writePoolEntry(out, 7, 3); // #4
			writeUtf8(out, "constants"); // #5
			writeUtf8(out, "()V"); // #6
			writeUtf8(out, "Code"); // #7
			writeUtf8(out, "java/lang/String"); // #8
			writePoolEntry(out, 7, 8); // #9
			writeUtf8(out, "(I)I"); // #10

			// Exchange the locations of the two constants when requested.
			if (reorder) {
				writeMethodHandle(out, 6, 16); // #11
			} else {
				writePoolEntry(out, 16, 10); // #11
			}

			writeUtf8(out, "java/lang/Math"); // #12
			writePoolEntry(out, 7, 12); // #13
			writeUtf8(out, "abs"); // #14
			writePoolEntry(out, 12, 14, 10); // #15
			writePoolEntry(out, 10, 13, 15); // #16

			if (reorder) {
				writePoolEntry(out, 16, 10); // #17
			} else {
				writeMethodHandle(out, 6, 16); // #17
			}

			writeUtf8(out, "BootstrapMethods"); // #18
			writeUtf8(out, "java/lang/invoke/ConstantBootstraps"); // #19
			writePoolEntry(out, 7, 19); // #20
			writeUtf8(out, "nullConstant"); // #21
			writeUtf8(out,
					"(Ljava/lang/invoke/MethodHandles$Lookup;"
					+ "Ljava/lang/String;Ljava/lang/Class;)"
					+ "Ljava/lang/Object;"); // #22
			writePoolEntry(out, 12, 21, 22); // #23
			writePoolEntry(out, 10, 20, 23); // #24
			writeMethodHandle(out, 6, 24); // #25

			writeUtf8(out, "constant"); // #26
			writeUtf8(out, "Ljava/lang/String;"); // #27
			writePoolEntry(out, 12, 26, 27); // #28
			writePoolEntry(out, 17, 0, 28); // #29

			writeUtf8(out, "explicitCast"); // #30
			writeUtf8(out,
					"(Ljava/lang/invoke/MethodHandles$Lookup;"
					+ "Ljava/lang/String;Ljava/lang/Class;"
					+ "Ljava/lang/Object;)Ljava/lang/Object;"); // #31
			writePoolEntry(out, 12, 30, 31); // #32
			writePoolEntry(out, 10, 20, 32); // #33
			writeMethodHandle(out, 6, 33); // #34
			writeUtf8(out, "castConstant"); // #35
			writePoolEntry(out, 12, 35, 27); // #36
			writePoolEntry(out, 17, 1, 36); // #37

			writeUtf8(out, "java/lang/Integer"); // #38
			writePoolEntry(out, 7, 38); // #39
			writeUtf8(out, "MAX_VALUE"); // #40
			writeUtf8(out, "I"); // #41
			writePoolEntry(out, 12, 40, 41); // #42
			writePoolEntry(out, 9, 39, 42); // #43
			writeMethodHandle(out, 2, 43); // #44

			// Class declaration.
			out.writeShort(0x0021); // public, super
			out.writeShort(2); // this_class
			out.writeShort(4); // super_class
			out.writeShort(0); // interfaces_count
			out.writeShort(0); // fields_count
			out.writeShort(1); // methods_count

			// public static void constants()
			out.writeShort(0x0009);
			out.writeShort(5);
			out.writeShort(6);
			out.writeShort(1); // attributes_count

			byte[] code = {
					0x12, (byte) methodTypeIndex, 0x57,
					0x13, 0, (byte) methodTypeIndex, 0x57,
					0x12, (byte) methodHandleIndex, 0x57,
					0x13, 0, (byte) methodHandleIndex, 0x57,
					0x12, 29, 0x57,
					0x12, 37, 0x57,
					0x12, 44, 0x57,
					(byte) 0xB1
			};

			// Code attribute.
			out.writeShort(7);
			out.writeInt(12 + code.length);
			out.writeShort(1); // max_stack
			out.writeShort(0); // max_locals
			out.writeInt(code.length);
			out.write(code);
			out.writeShort(0); // exception_table_length
			out.writeShort(0); // attributes_count

			// Class-level BootstrapMethods attribute.
			out.writeShort(1);
			out.writeShort(18);
			out.writeInt(12);
			out.writeShort(2);

			out.writeShort(25); // nullConstant
			out.writeShort(0); // no arguments

			out.writeShort(34); // explicitCast
			out.writeShort(1); // one argument
			out.writeShort(29); // another dynamic constant
		}

		return bytes.toByteArray();
	}
}
