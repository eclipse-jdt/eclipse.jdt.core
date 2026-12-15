/*******************************************************************************
 * Copyright (c) 2006, 2026 IBM Corporation and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     IBM Corporation - initial API and implementation
 *     Jesper Steen Moeller - Contributions for:
 *         Bug 407297: [1.8][compiler] Control generation of parameter names by option
 *******************************************************************************/
package org.eclipse.jdt.compiler.tool.tests;

import static org.eclipse.jdt.core.tests.compiler.regression.AbstractBatchCompilerTest.OUTPUT_DIR_PLACEHOLDER;

import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.lang.model.SourceVersion;
import javax.tools.*;
import javax.tools.JavaCompiler.CompilationTask;
import javax.tools.JavaFileObject.Kind;
import junit.framework.TestCase;
import org.eclipse.jdt.compiler.tool.tests.AbstractCompilerToolTest.CompilerInvocationDiagnosticListener;
import org.eclipse.jdt.internal.compiler.classfmt.ClassFileConstants;
import org.eclipse.jdt.internal.compiler.classfmt.ClassFileReader;
import org.eclipse.jdt.internal.compiler.classfmt.ClassFormatException;
import org.eclipse.jdt.internal.compiler.impl.CompilerOptions;
import org.eclipse.jdt.internal.compiler.tool.EclipseCompiler;
import org.eclipse.jdt.internal.compiler.tool.EclipseFileManager;

public class CompilerToolTests extends TestCase {
	private static final boolean DEBUG = false;

	public CompilerToolTests(String name) {
		super(name);
	}

	private JavaCompiler compiler;
	static final String[] ONE_ARG_OPTIONS = {
		"-cp",
		"-classpath",
		"-bootclasspath",
		"-sourcepath",
		"-extdirs",
		"-endorseddirs",
		"-d",
		"-encoding",
		"-source",
		"-target",
		"-maxProblems",
		"-log",
		"-repeat",
		"-processorpath",
		"-s",
		"-processor",
		"-classNames"
	};
	static final String[] ZERO_ARG_OPTIONS = {
		"-1.8",
		"-8",
		"-8.0",
		"-deprecation",
		"-nowarn",
		"-warn:none",
		"-?:warn",
		"-g",
		"-g:lines",
		"-g:source",
		"-g:vars",
		"-g:lines,vars",
		"-g:none",
		"-preserveAllLocals",
		"-X",
		"-O",
		"-proceedOnError",
		"-proceedOnError:Fatal",
		"-verbose",
		"-referenceInfo",
		"-progress",
		"-time",
		"-noExit",
		"-inlineJSR",
		"-enableJavadoc",
		"-Xemacs",
		"-?",
		"-help",
		"-v",
		"-version",
		"-showversion",
		"-XprintRounds",
		"-XprintProcessorInfo",
		"-proc:none",
		"-proc:only",
		"-parameters",
		"-genericsignature"
	};
static final String[] FAKE_ZERO_ARG_OPTIONS = new String[] {
	// a series of fake options to test the behavior upon ignored and
	// pass-through options
	"-Jignore",
	"-Xignore",
	"-Akey=value",
};

	private void displayLocation(StandardJavaFileManager manager, StandardLocation standardLocation) {
		System.out.println(standardLocation.getName());
		Iterable<? extends File> location = manager.getLocation(standardLocation);
		if (location == null) return;
		for (File f : location) {
			System.out.println(f.getAbsolutePath());
		}
	}

	@Override
	protected void setUp() throws Exception {
		ServiceLoader<JavaCompiler> javaCompilerLoader = ServiceLoader.load(JavaCompiler.class, EclipseCompiler.class.getClassLoader());
//		int compilerCounter = 0;
		for (JavaCompiler javaCompiler : javaCompilerLoader) {
//			compilerCounter++;
			if (javaCompiler instanceof EclipseCompiler) {
				compiler = javaCompiler;
			}
		}
//		assertEquals("Only one compiler available", 1, compilerCounter);
	}

	@Override
	protected void tearDown() throws Exception {
		compiler = null;
	}

	public void testCheckOptions() {
		assertNotNull("No compiler found", compiler);
		for (String option : ONE_ARG_OPTIONS) {
			assertEquals(option + " requires 1 argument", 1, compiler.isSupportedOption(option));
		}
		for (String option : ZERO_ARG_OPTIONS) {
			assertEquals(option + " requires no argument", 0, compiler.isSupportedOption(option));
		}
		for (String option : FAKE_ZERO_ARG_OPTIONS) {
			assertEquals(option + " requires no argument", 0, compiler.isSupportedOption(option));
		}
	}

	public void testCompilerOneClassWithSystemCompiler() {
		JavaCompiler systemCompiler = ToolProvider.getSystemJavaCompiler();
		if (systemCompiler == null) {
			System.out.println("No system java compiler available");
			return;
		}
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File inputFile = new File(tmpFolder, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class X {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		// System compiler
		StandardJavaFileManager manager = systemCompiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

		ForwardingJavaFileManager<JavaFileManager> forwardingJavaFileManager = new ForwardingJavaFileManager<>(manager) {
			@Override
			public FileObject getFileForInput(Location location, String packageName, String relativeName)
					throws IOException {
				if (DEBUG) {
					System.out.println("Create file for input : " + packageName + " " + relativeName + " in location " + location);
				}
				return super.getFileForInput(location, packageName, relativeName);
			}
			@Override
			public JavaFileObject getJavaFileForInput(Location location, String className, Kind kind)
					throws IOException {
				if (DEBUG) {
					System.out.println("Create java file for input : " + className + " in location " + location);
				}
				return super.getJavaFileForInput(location, className, kind);
			}
			@Override
			public JavaFileObject getJavaFileForOutput(Location location,
					String className,
					Kind kind,
					FileObject sibling) throws IOException {

				if (DEBUG) {
					System.out.println("Create .class file for " + className + " in location " + location + " with sibling " + sibling.toUri());
				}
				JavaFileObject javaFileForOutput = super.getJavaFileForOutput(location, className, kind, sibling);
				if (DEBUG) {
					System.out.println(javaFileForOutput.toUri());
				}
				return javaFileForOutput;
			}
		};
		// create new list containing inputfile
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);
		StringWriter stringWriter = new StringWriter();
		PrintWriter printWriter = new PrintWriter(stringWriter);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
 		CompilationTask task = systemCompiler.getTask(printWriter, forwardingJavaFileManager, null, options, null, units);
 		assertTrue("Has location CLASS_OUPUT ", forwardingJavaFileManager.hasLocation(StandardLocation.CLASS_OUTPUT));
		Boolean result = task.call();

 		if (!result.booleanValue()) {
 			System.err.println("Compilation failed: " + stringWriter.getBuffer().toString());
 	 		assertTrue("Compilation failed ", false);
 		}
		// check that the .class file exist for X
		assertTrue("delete failed", inputFile.delete());
	}

	/*
	 * Run the system compiler using the Eclipse java file manager
	 * TODO need to investigate why rt.jar gets removed from the PLATFORM_CLASSPATH location
	 */
	public void testCompilerOneClassWithSystemCompiler2() {
		// System compiler
		JavaCompiler systemCompiler = ToolProvider.getSystemJavaCompiler();
		if (systemCompiler == null) {
			System.out.println("No system java compiler available");
			return;
		}
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File inputFile = new File(tmpFolder, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class X {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

		ForwardingJavaFileManager<JavaFileManager> forwardingJavaFileManager = new ForwardingJavaFileManager<>(manager) {
			@Override
			public FileObject getFileForInput(Location location, String packageName, String relativeName)
					throws IOException {
				if (DEBUG) {
					System.out.println("Create file for input : " + packageName + " " + relativeName + " in location " + location);
				}
				return super.getFileForInput(location, packageName, relativeName);
			}
			@Override
			public JavaFileObject getJavaFileForInput(Location location, String className, Kind kind)
					throws IOException {
				if (DEBUG) {
					System.out.println("Create java file for input : " + className + " in location " + location);
				}
				return super.getJavaFileForInput(location, className, kind);
			}
			@Override
			public JavaFileObject getJavaFileForOutput(Location location,
					String className,
					Kind kind,
					FileObject sibling) throws IOException {

				if (DEBUG) {
					System.out.println("Create .class file for " + className + " in location " + location + " with sibling " + sibling.toUri());
				}
				JavaFileObject javaFileForOutput = super.getJavaFileForOutput(location, className, kind, sibling);
				if (DEBUG) {
					System.out.println(javaFileForOutput.toUri());
				}
				return javaFileForOutput;
			}
			@Override
			public String inferBinaryName(Location location, JavaFileObject file) {
				String binaryName = super.inferBinaryName(location, file);
				if (DEBUG) {
					System.out.println("binary name: " + binaryName);
				}
				return binaryName;
			}
			@Override
			public Iterable<JavaFileObject> list(Location location, String packageName, Set<Kind> kinds, boolean recurse)
					throws IOException {
				Iterable<JavaFileObject> list = super.list(location, packageName, kinds, recurse);
				if (DEBUG) {
					System.out.println("start list: ");
					for (JavaFileObject fileObject : list) {
						System.out.println(fileObject.getName());
					}
					System.out.println("end   list: ");
				}
				return list;
			}
		};
		// create new list containing input file
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);
		StringWriter stringWriter = new StringWriter();
		PrintWriter printWriter = new PrintWriter(stringWriter);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
		CompilationTask task = systemCompiler.getTask(printWriter, forwardingJavaFileManager, null, options, null, units);

		if (DEBUG) {
			System.out.println("Has location CLASS_OUPUT : " + forwardingJavaFileManager.hasLocation(StandardLocation.CLASS_OUTPUT));
		}

		Boolean result = task.call();
		displayLocation(manager, StandardLocation.CLASS_PATH);
		displayLocation(manager, StandardLocation.PLATFORM_CLASS_PATH);

		if (!result.booleanValue()) {
			System.err.println("Compilation failed: " + stringWriter.getBuffer().toString());
			assertTrue("Compilation failed ", false);
		}
		// check that the .class file exist for X
		assertTrue("delete failed", inputFile.delete());
	}

	public void testCompilerOneClassWithEclipseCompiler() {
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File inputFile = new File(tmpFolder, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class X {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		// System compiler
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

		ForwardingJavaFileManager<StandardJavaFileManager> forwardingJavaFileManager = new ForwardingJavaFileManager<>(manager) {
			@Override
			public FileObject getFileForInput(Location location, String packageName, String relativeName)
					throws IOException {
				if (DEBUG) {
					System.out.println("Create file for input : " + packageName + " " + relativeName + " in location " + location);
				}
				return super.getFileForInput(location, packageName, relativeName);
			}
			@Override
			public JavaFileObject getJavaFileForInput(Location location, String className, Kind kind)
					throws IOException {
				if (DEBUG) {
					System.out.println("Create java file for input : " + className + " in location " + location);
				}
				return super.getJavaFileForInput(location, className, kind);
			}
			@Override
			public JavaFileObject getJavaFileForOutput(Location location,
					String className,
					Kind kind,
					FileObject sibling) throws IOException {

				if (DEBUG) {
					System.out.println("Create .class file for " + className + " in location " + location + " with sibling " + sibling.toUri());
				}
				JavaFileObject javaFileForOutput = super.getJavaFileForOutput(location, className, kind, sibling);
				if (DEBUG) {
					System.out.println(javaFileForOutput.toUri());
				}
				return javaFileForOutput;
			}
		};
		// create new list containing input file
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);
		StringWriter stringWriter = new StringWriter();
		PrintWriter printWriter = new PrintWriter(stringWriter);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
 		CompilationTask task = compiler.getTask(printWriter, forwardingJavaFileManager, null, options, null, units);
 		// check the classpath location
 		assertTrue("Has no location CLASS_OUPUT", forwardingJavaFileManager.hasLocation(StandardLocation.CLASS_OUTPUT));
		Boolean result = task.call();
		printWriter.flush();
		printWriter.close();
 		if (!result.booleanValue()) {
 			System.err.println("Compilation failed: " + stringWriter.getBuffer().toString());
 	 		assertTrue("Compilation failed ", false);
 		}
 		ClassFileReader reader = null;
 		try {
			reader = ClassFileReader.read(new File(tmpFolder, "p/X.class"), true);
		} catch (ClassFormatException e) {
			assertTrue("Should not happen", false);
		} catch (IOException e) {
			assertTrue("Should not happen", false);
		}
		assertNotNull("No reader", reader);
		// This needs fix. This test case by design will produce different output every compiler version.
 		assertEquals("Wrong value", ClassFileConstants.getLatestJDKLevel(), reader.getVersion()); // TODO: Fix this for JDK11
		// check that the .class file exist for X
		assertTrue("delete failed", inputFile.delete());
	}

	public void testCompilerOneClassWithEclipseCompiler2() {
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File inputFile = new File(tmpFolder, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class X {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		// System compiler
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

		ForwardingJavaFileManager<StandardJavaFileManager> forwardingJavaFileManager = new ForwardingJavaFileManager<>(manager) {
			@Override
			public JavaFileObject getJavaFileForOutput(Location location,
					String className,
					Kind kind,
					FileObject sibling) throws IOException {

				if (DEBUG) {
					System.out.println("EC: Create .class file for " + className + " in location " + location + " with sibling " + sibling.toUri());
				}
				JavaFileObject javaFileForOutput = super.getJavaFileForOutput(location, className, kind, sibling);
				if (DEBUG) {
					System.out.println(javaFileForOutput.toUri());
				}
				return javaFileForOutput;
			}
		};
		// create new list containing inputfile
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);
		StringWriter stringWriter = new StringWriter();
		PrintWriter printWriter = new PrintWriter(stringWriter);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
		options.add("-" + CompilerOptions.getFirstSupportedJavaVersion());
 		CompilationTask task = compiler.getTask(printWriter, forwardingJavaFileManager, null, options, null, units);
 		// check the classpath location
 		assertTrue("Has no location CLASS_OUPUT", forwardingJavaFileManager.hasLocation(StandardLocation.CLASS_OUTPUT));
		Boolean result = task.call();
		printWriter.flush();
		printWriter.close();
		if (!result.booleanValue()) {
			System.err.println("Compilation failed: " + stringWriter.getBuffer().toString());
			assertTrue("Compilation failed ", false);
		}
		File outputFile = new File(tmpFolder, "p/X.class");
		assertTrue(outputFile.exists());
		ClassFileReader reader = null;
		try {
			reader = ClassFileReader.read(outputFile);
		} catch (ClassFormatException e) {
			assertTrue("Should not happen", false);
		} catch (IOException e) {
			assertTrue("Should not happen", false);
		}
		assertNotNull("No reader", reader);
		assertEquals("Not a 1.8 .class file", ClassFileConstants.JDK1_8, reader.getVersion());

		stringWriter = new StringWriter();
		printWriter = new PrintWriter(stringWriter);
		task = compiler.getTask(printWriter, forwardingJavaFileManager, null, options, null, units);
		// check the classpath location
		assertTrue("Has no location CLASS_OUPUT", forwardingJavaFileManager.hasLocation(StandardLocation.CLASS_OUTPUT));
		result = task.call();
		printWriter.flush();
		printWriter.close();
		if (!result.booleanValue()) {
			System.err.println("Compilation failed: " + stringWriter.getBuffer().toString());
			assertTrue("Compilation failed ", false);
		}
		// check that the .class file exist for X
		assertTrue("delete failed", inputFile.delete());
	}

	public void testCompilerOneClassWithEclipseCompiler3() {
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File inputFile = new File(tmpFolder, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class X {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		// System compiler
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

		@SuppressWarnings("resource")
		ForwardingJavaFileManager<StandardJavaFileManager> forwardingJavaFileManager = new ForwardingJavaFileManager<>(manager) {
			@Override
			public JavaFileObject getJavaFileForOutput(Location location,
					String className,
					Kind kind,
					FileObject sibling) throws IOException {

				if (DEBUG) {
					System.out.println("Create .class file for " + className + " in location " + location + " with sibling " + sibling.toUri());
				}
				JavaFileObject javaFileForOutput = super.getJavaFileForOutput(location, className, kind, sibling);
				if (DEBUG) {
					System.out.println(javaFileForOutput.toUri());
				}
				return javaFileForOutput;
			}
		};
		// create new list containing inputfile
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);
		StringWriter stringWriter = new StringWriter();
		PrintWriter printWriter = new PrintWriter(stringWriter);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
 		CompilationTask task = compiler.getTask(printWriter, manager, null, options, null, units);
 		// check the classpath location
 		assertTrue("Has no location CLASS_OUPUT", forwardingJavaFileManager.hasLocation(StandardLocation.CLASS_OUTPUT));
		Boolean result = task.call();
		printWriter.flush();
		printWriter.close();
 		if (!result.booleanValue()) {
 			System.err.println("Compilation failed: " + stringWriter.getBuffer().toString());
 	 		assertTrue("Compilation failed ", false);
 		}

		try {
			task.call();
			assertTrue("Should not get there", false);
		} catch (IllegalStateException e) {
			// ignore: expected
		}

		// check that the .class file exist for X
		assertTrue("delete failed", inputFile.delete());
	}

	public void testCompilerOneClassWithEclipseCompiler4() throws IOException {
		JavaCompiler systemCompiler = ToolProvider.getSystemJavaCompiler();
		if (systemCompiler == null) {
			System.out.println("No system java compiler available");
			return;
		}
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File inputFile = new File(tmpFolder, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class X {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		// create new list containing inputfile
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		StandardJavaFileManager manager = systemCompiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);
		StringWriter stringWriter = new StringWriter();
		PrintWriter printWriter = new PrintWriter(stringWriter);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
		CompilationTask task = compiler.getTask(null, null, null, options, null, units);
		// check the classpath location
		Boolean result = task.call();
		printWriter.flush();
		printWriter.close();
		if (!result.booleanValue()) {
			System.err.println("Compilation failed: " + stringWriter.getBuffer().toString());
			assertTrue("Compilation failed ", false);
		}
		// check that the .class file exist for X
		assertTrue("delete failed", inputFile.delete());
		manager.close();
	}

	public void testCompilerOneClassWithEclipseCompiler5() {
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File inputFile = new File(tmpFolder, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class X extends File {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		// System compiler
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
		ByteArrayOutputStream errBuffer = new ByteArrayOutputStream();
		PrintWriter err = new PrintWriter(errBuffer);
		CompilerInvocationDiagnosticListener compilerInvocationDiagnosticListener = new CompilerInvocationDiagnosticListener(err);
		CompilationTask task = compiler.getTask(ignoreOutput(), manager, compilerInvocationDiagnosticListener, options, null, units);
		// check the classpath location
		Boolean result = task.call();
		err.flush();
		err.close();
		assertFalse(errBuffer.toString().isEmpty());
		assertTrue(compilerInvocationDiagnosticListener.kind != CompilerInvocationDiagnosticListener.NONE);
		if (!result.booleanValue()) {
			assertFalse("Compilation did not fail", false);
		}
		// check that the .class file exist for X
		assertTrue("delete failed", inputFile.delete());
	}

	public void testCompilerOneClassWithEclipseCompiler6() {
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File packageFolder = new File(tmpFolder, "p");
		if (!packageFolder.mkdirs()) {
			return;
		}
		File inputFile = new File(packageFolder, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class X extends File {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		// System compiler
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
		options.add("-sourcepath");
		options.add(tmpFolder);
		ByteArrayOutputStream errBuffer = new ByteArrayOutputStream();
		PrintWriter err = new PrintWriter(errBuffer);
		CompilerInvocationDiagnosticListener compilerInvocationDiagnosticListener = new CompilerInvocationDiagnosticListener(err) {
			@Override
			public void report(Diagnostic<? extends JavaFileObject> diagnostic) {
				JavaFileObject source = diagnostic.getSource();
				assertNotNull("No source", source);
				super.report(diagnostic);
			}
		};
		CompilationTask task = compiler.getTask(null, manager, compilerInvocationDiagnosticListener, options, null, units);
		// check the classpath location
		Boolean result = task.call();
		err.flush();
		err.close();
		assertFalse(errBuffer.toString().isEmpty());
		assertTrue(compilerInvocationDiagnosticListener.kind != CompilerInvocationDiagnosticListener.NONE);
		if (!result.booleanValue()) {
			assertFalse("Compilation did not fail", false);
		}
		// check that the .class file exist for X
		assertTrue("delete failed", inputFile.delete());
		assertTrue("delete failed", packageFolder.delete());
	}

	public void testCompilerOneClassWithEclipseCompiler7() {
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File inputFile = new File(tmpFolder, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class X extends File {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		// System compiler
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
		options.add("-sourcepath");
		options.add(tmpFolder);
		ByteArrayOutputStream errBuffer = new ByteArrayOutputStream();
		PrintWriter err = new PrintWriter(errBuffer);
		CompilerInvocationDiagnosticListener compilerInvocationDiagnosticListener = new CompilerInvocationDiagnosticListener(err) {
			@Override
			public void report(Diagnostic<? extends JavaFileObject> diagnostic) {
				JavaFileObject source = diagnostic.getSource();
				assertNotNull("No source", source);
				super.report(diagnostic);
			}
		};
		CompilationTask task = compiler.getTask(ignoreOutput(), manager, compilerInvocationDiagnosticListener, options, null, units);
		// check the classpath location
		Boolean result = task.call();
		err.flush();
		err.close();
		assertFalse(errBuffer.toString().isEmpty());
		assertTrue(compilerInvocationDiagnosticListener.kind != CompilerInvocationDiagnosticListener.NONE);
		if (!result.booleanValue()) {
			assertFalse("Compilation did not fail", false);
		}
		// check that the .class file exist for X
		assertTrue("delete failed", inputFile.delete());
	}

	private PrintWriter ignoreOutput() {
		return new PrintWriter(new StringWriter());
	}

	public void testCompilerOneModuleWithEclipseCompiler() {
		String tmpFolder = System.getProperty("java.io.tmpdir") + "/src/java";
		File tempDir= new File(tmpFolder + "/bar");
		tempDir.mkdirs();
		File inputFile1 = new File(tmpFolder, "module-info.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile1));
			writer.write(
				"module bar {\n" + 
				"    exports bar;\n" + 
				"}\n");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		File inputFile2 = new File(tmpFolder + "/bar", "Library.java");
		writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile2));
			writer.write(
				"package bar;\n" + 
				"public class Library { /**/ }\n");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

		ForwardingJavaFileManager<StandardJavaFileManager> forwardingJavaFileManager = new ForwardingJavaFileManager<>(manager) {
			@Override
			public FileObject getFileForInput(Location location, String packageName, String relativeName)
					throws IOException {
				if (DEBUG) {
					System.out.println("Create file for input : " + packageName + " " + relativeName + " in location " + location);
				}
				return super.getFileForInput(location, packageName, relativeName);
			}
			@Override
			public JavaFileObject getJavaFileForInput(Location location, String className, Kind kind)
					throws IOException {
				if (DEBUG) {
					System.out.println("Create java file for input : " + className + " in location " + location);
				}
				return super.getJavaFileForInput(location, className, kind);
			}
			@Override
			public JavaFileObject getJavaFileForOutput(Location location,
					String className,
					Kind kind,
					FileObject sibling) throws IOException {

				if (DEBUG) {
					System.out.println("Create .class file for " + className + " in location " + location + " with sibling " + sibling.toUri());
				}
				JavaFileObject javaFileForOutput = super.getJavaFileForOutput(location, className, kind, sibling);
				if (DEBUG) {
					System.out.println(javaFileForOutput.toUri());
				}
				return javaFileForOutput;
			}
		};
		// create new list containing input file
		List<File> files = new ArrayList<>();
		files.add(inputFile1);
		files.add(inputFile2);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);
		StringWriter stringWriter = new StringWriter();
		PrintWriter printWriter = new PrintWriter(stringWriter);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder + "/target/classes");
 		CompilationTask task = compiler.getTask(printWriter, forwardingJavaFileManager, null, options, null, units);
 		// check the classpath location
 		assertTrue("Has no location CLASS_OUPUT", forwardingJavaFileManager.hasLocation(StandardLocation.CLASS_OUTPUT));
		Boolean result = task.call();
		printWriter.flush();
		printWriter.close();
 		if (!result.booleanValue()) {
 			System.err.println("Compilation failed: " + stringWriter.getBuffer().toString());
 	 		assertTrue("Compilation failed ", false);
 		}
 		try {
			ClassFileReader.read(new File(tmpFolder + "/target/classes", "module-info.class"), true);
		} catch (ClassFormatException e) {
			assertTrue("Should not happen", false);
		} catch (IOException e) {
			assertTrue("Should not happen", false);
		}
 		try {
			ClassFileReader.read(new File(tmpFolder + "/target/classes", "bar/Library.class"), true);
		} catch (ClassFormatException e) {
			assertTrue("Should not happen", false);
		} catch (IOException e) {
			assertTrue("Should not happen", false);
		}
		// check that the .class file exist for module-info.class and library.class
		assertTrue("delete failed", inputFile1.delete());
		assertTrue("delete failed", inputFile2.delete());
	}

	// Test that JavaFileManager#inferBinaryName returns null for invalid file
	public void testInferBinaryName() {
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File dir = new File(tmpFolder, "src" + System.currentTimeMillis());
		dir.mkdirs();
		File inputFile = new File(dir, "test.txt");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write("This is not a valid Java file");
			writer.flush();
			writer.close();
		} catch (IOException e) {
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
				}
			}
		}
		try {
			StandardJavaFileManager fileManager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

			List<File> fins = new ArrayList<>();
			fins.add(dir);
			JavaFileManager.Location sourceLoc = javax.tools.StandardLocation.SOURCE_PATH;
			fileManager.setLocation(sourceLoc, fins);

			Set<JavaFileObject.Kind> fileTypes = new HashSet<>();
			fileTypes.add(JavaFileObject.Kind.OTHER);

			Iterable<? extends JavaFileObject> compilationUnits = fileManager.list(sourceLoc, "", fileTypes, true);
			JavaFileObject invalid = null;
			for (JavaFileObject javaFileObject : compilationUnits) {
				invalid = javaFileObject;
				break;
			}
			String inferredName = fileManager.inferBinaryName(sourceLoc, invalid);
			fileManager.close();
			assertNull("Should return null for invalid file", inferredName);
		} catch (IOException e) {
			e.printStackTrace();
		}
		assertTrue("delete failed", inputFile.delete());
		assertTrue("delete failed", dir.delete());
	}
	public void testFileManager() {
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File dir = new File(tmpFolder, "src" + System.currentTimeMillis());
		dir.mkdirs();
		File inputFile = new File(dir, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write("public class X {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		try {
			//JavaCompiler systemCompiler = ToolProvider.getSystemJavaCompiler();
			StandardJavaFileManager fileManager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

			List<File> fins = new ArrayList<>();
			fins.add(dir);

			JavaFileManager.Location sourceLoc = javax.tools.StandardLocation.SOURCE_PATH;
				fileManager.setLocation(sourceLoc, fins);

			Set<JavaFileObject.Kind> fileTypes = new HashSet<>();
			fileTypes.add(JavaFileObject.Kind.SOURCE);

			Iterable<? extends JavaFileObject> compilationUnits = fileManager.list(sourceLoc, "", fileTypes, true);

			Iterator<? extends JavaFileObject> it = compilationUnits.iterator();
			StringBuilder builder = new StringBuilder();
			while (it.hasNext()) {
				JavaFileObject next = it.next();
				String name = next.getName();
				name = name.replace('\\', '/');
				int lastIndexOf = name.lastIndexOf('/');
				builder.append(name.substring(lastIndexOf + 1));
			}
			assertEquals("Wrong contents", "X.java", String.valueOf(builder));

			List<File> files = new ArrayList<>();
			files.add(dir);
			try {
				fileManager.getJavaFileObjectsFromFiles(files);
				fail("IllegalArgumentException should be thrown but not");
			} catch(IllegalArgumentException iae) {
				// Do nothing
			}

			fileManager.close();
		} catch (IOException e) {
			e.printStackTrace();
		}
		// check that the .class file exist for X
		assertTrue("delete failed", inputFile.delete());
		assertTrue("delete failed", dir.delete());
	}
	public void testFileManager2() {
		String tmpFolder = System.getProperty("java.io.tmpdir");
		File dir = new File(tmpFolder, "src" + System.currentTimeMillis());
		dir.mkdirs();
		File dir2 = new File(dir, "src2");
		dir2.mkdirs();
		File inputFile = new File(dir, "X.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write("public class X {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		File inputFile2 = new File(dir2, "X2.java");
		writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile2));
			writer.write("public class X2 {}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}
		try {
			//JavaCompiler systemCompiler = ToolProvider.getSystemJavaCompiler();
			StandardJavaFileManager fileManager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

			List<File> fins = new ArrayList<>();
			fins.add(dir);

			JavaFileManager.Location sourceLoc = javax.tools.StandardLocation.SOURCE_PATH;
				fileManager.setLocation(sourceLoc, fins);

			Set<JavaFileObject.Kind> fileTypes = new HashSet<>();
			fileTypes.add(JavaFileObject.Kind.SOURCE);

			Iterable<? extends JavaFileObject> compilationUnits = fileManager.list(sourceLoc, "", fileTypes, true);

			Iterator<? extends JavaFileObject> it = compilationUnits.iterator();
			List<String> names = new ArrayList<>();
			while (it.hasNext()) {
				JavaFileObject next = it.next();
				String name = next.getName();
				name = name.replace('\\', '/');
				int lastIndexOf = name.lastIndexOf('/');
				names.add(name.substring(lastIndexOf + 1));
			}
			Collections.sort(names);
			assertEquals("Wrong contents", "[X.java, X2.java]", names.toString());
			fileManager.close();
		} catch (IOException e) {
			e.printStackTrace();
		}
		// check that the .class file exist for X
		assertTrue("delete failed", inputFile2.delete());
		assertTrue("delete failed", dir2.delete());
		assertTrue("delete failed", inputFile.delete());
		assertTrue("delete failed", dir.delete());
	}


	public void testCompilerUnusedVariable() throws Exception {
		String tmpFolder = new File(System.getProperty("java.io.tmpdir")).toPath().normalize().toAbsolutePath().toString();
		File inputFile = new File(tmpFolder, "NoWarn.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class NoWarn {"
				+ "private String unused=\"testUnused\";}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}

		// System compiler
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

		// create new list containing inputfile
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);
		StringWriter stringWriter = new StringWriter();
		PrintWriter printWriter = new PrintWriter(stringWriter);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);

		//Add warnings to the compiler
		options.add("-warn:+unused");
		//Add nowarn to prevent warnings in the created directory
		options.add("-nowarn:["+ inputFile.getParent() + "]");

 		CompilationTask task = compiler.getTask(printWriter, manager, null, options, null, units);
		task.call();
		printWriter.flush();
		printWriter.close();

		//passing in the directory to no warn should ignore the path - resulting in no warnings.
		assertEquals("Expected no warnings to be generated.", "", stringWriter.toString());
	}
	public void testCompilerUnusedVariable2() throws Exception {
		String tmpFolder = new File(System.getProperty("java.io.tmpdir")).toPath().normalize().toAbsolutePath().toString();
		File inputFile = new File(tmpFolder, "NoWarn.java");
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(
				"package p;\n" +
				"public class NoWarn {\n" +
				"@SuppressWarnings(\"unused\")\n" +
				"private String unused=\"testUnused\";}");
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}

		// System compiler
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

		// create new list containing inputfile
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);
		StringWriter stringWriter = new StringWriter();
		PrintWriter printWriter = new PrintWriter(stringWriter);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
		final List<Diagnostic<JavaFileObject>> errors = new ArrayList<>();
 		CompilationTask task = compiler.getTask(printWriter, manager, new DiagnosticListener<JavaFileObject>() {

			@SuppressWarnings("unchecked")
			@Override
			public void report(Diagnostic<? extends JavaFileObject> diagnostic) {
				errors.add((Diagnostic<JavaFileObject>) diagnostic);
			}

		}, options, null, units);
		task.call();
		printWriter.flush();
		printWriter.close();

		//passing in the directory to no warn should ignore the path - resulting in no warnings.
		assertEquals("No error should be reported", 0, errors.size());
	}

	private void suppressTest(String fileName, String source, String expectedDiagnostics, String expectedOutput) throws Exception {
		String tmpFolder = new File(System.getProperty("java.io.tmpdir")).toPath().normalize().toAbsolutePath().toString();
		File inputFile = new File(tmpFolder, fileName);
		BufferedWriter writer = null;
		try {
			writer = new BufferedWriter(new FileWriter(inputFile));
			writer.write(source);
			writer.flush();
			writer.close();
		} catch (IOException e) {
			// ignore
		} finally {
			if (writer != null) {
				try {
					writer.close();
				} catch (IOException e) {
					// ignore
				}
			}
		}

		// System compiler
		StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset());

		// create new list containing inputfile
		List<File> files = new ArrayList<>();
		files.add(inputFile);
		Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(files);
		StringWriter stringWriter = new StringWriter();
		PrintWriter printWriter = new PrintWriter(stringWriter);

		List<String> options = new ArrayList<>();
		options.add("-d");
		options.add(tmpFolder);
		options.add("-warn:+unused,boxing");
		final List<Diagnostic<JavaFileObject>> errors = new ArrayList<>();
 		CompilationTask task = compiler.getTask(printWriter, manager, new DiagnosticListener<JavaFileObject>() {

			@SuppressWarnings("unchecked")
			@Override
			public void report(Diagnostic<? extends JavaFileObject> diagnostic) {
				errors.add((Diagnostic<JavaFileObject>) diagnostic);
			}

		}, options, null, units);
		task.call();
		printWriter.flush();
		printWriter.close();

		assertEquals("Unexpected diagnostics:", expectedDiagnostics,
				errors.stream()
				.map(d -> d.getKind().toString() + ' ' + 
						d.getLineNumber() + ": " + d.getMessage(Locale.getDefault()))
				.collect(Collectors.joining("\n")));

		
		String expected = expectedOutput.replaceAll(OUTPUT_DIR_PLACEHOLDER, normalized(tmpFolder));
		String actual = normalized(stringWriter.toString());
		
		assertEquals("Unexpected output:", expected, actual);
	}

	private static String normalized(String s) {
		s = convertToIndependantLineDelimiter(s);
		if(File.separatorChar != '/') {
			s = s.replace(File.separatorChar, '/');
		}
		return s;
	}

	public static String convertToIndependantLineDelimiter(String source) {
		if (source == null) return "";
	    if (source.indexOf('\n') == -1 && source.indexOf('\r') == -1) return source;
	    StringBuilder buffer = new StringBuilder();
	    for (int i = 0, length = source.length(); i < length; i++) {
	        char car = source.charAt(i);
	        if (car == '\r') {
	            buffer.append('\n');
	            if (i < length-1 && source.charAt(i+1) == '\n') {
	                i++; // skip \n after \r
	            }
	        } else {
	            buffer.append(car);
	        }
	    }
	    return buffer.toString();
	}
	
	public void testCompilerSimpleSuppressWarnings() throws Exception {
		suppressTest("p/SuppressTest.java", 
				"package p;\n" +
				"public class SuppressTest {\n" +
				"@SuppressWarnings(\"boxing\")\n" +
				"public Long get(long l) {\n" +
				"  Long result = l * 2;\n" +
				"  return result;\n" +
				"}\n}\n",
				"", "");
	}

	public void testCompilerNestedSuppressWarnings() throws Exception {
		suppressTest("p/SuppressTest.java", 
				"package p;\n" +
				"@SuppressWarnings(\"unused\")\n" +
				"public class SuppressTest {\n" +
				"private String unused=\"testUnused\";\n" +
				"@SuppressWarnings(\"boxing\")\n" +
				"public Long get(long l) {\n" +
				"  Long result = l * 2;\n" +
				"  return result;\n" +
				"}\n}\n",
				"", "");
	}

	public void testCompilerUnrelatedSuppressWarnings() throws Exception {
		suppressTest("p/SuppressTest.java", 
				"package p;\n" +
				"@SuppressWarnings(\"unused\")\n" +
				"public class SuppressTest {\n" +
				"private String unused=\"testUnused\";\n" +
				"public Long get(long l) {\n" +
				"  Long result = l * 2;\n" +
				"  return result;\n" +
				"}\n}\n",
				"WARNING 6: The expression of type long is boxed into java.lang.Long",
				"----------\n" +
				"1. WARNING in ---OUTPUT_DIR_PLACEHOLDER---/p/SuppressTest.java (at line 6)\n" +
				"	Long result = l * 2;\n" +
				"	              ^^^^^\n" +
				"The expression of type long is boxed into Long\n" +
				"----------\n" +
				"1 problem (1 warning)\n"
				);
	}

	/**
	 * See: https://github.com/eclipse-jdt/eclipse.jdt.core/issues/954
	 */
	public void testModuleCannotBeResolvedErrorMessageGh955() throws Exception {
		suppressTest(
				"module-info.java",
				"""
				module testmodule {
					requires aaa;
				}
				""",
				"ERROR 2: aaa cannot be resolved to a module",
				"""
				----------
				1. ERROR in ---OUTPUT_DIR_PLACEHOLDER---/module-info.java (at line 2)
					requires aaa;
					         ^^^
				aaa cannot be resolved to a module
				----------
				1 problem (1 error)
				"""
				);
	}

	public void testSupportedCompilerVersions() throws IOException {
		Set<SourceVersion> sourceVersions = compiler.getSourceVersions();
		SourceVersion[] values = SourceVersion.values();
		for (SourceVersion sourceVersion : values) {
			assertTrue("source version " + sourceVersion + " should be supported"
					+ "by compiler " + compiler.getClass().getName(), sourceVersions.contains(sourceVersion));
		}
	}

	/**
	 * Compiles a class featuring a possible name collision with another one being present in classpath. This can only
	 * happen on case insensitive file systems.
	 * @throws IOException  If I/O failure
	 */
	public void testCompilerOneClassWithPackageCollision() throws IOException {

		final String tempDir = System.getProperty("java.io.tmpdir");
		final String sep = File.separator;
		final String classes = "clazzes";
		Path targetDir = Paths.get(tempDir, sep, classes, sep, "de", sep, "tk", sep, "foo");
		Files.createDirectories(targetDir);

		// ********************************************************************************
		// 							Compile first source file
		// ********************************************************************************

		String source1 = """
			package de.tk.foo;

			public class Test {
			}""";

		Path sourceFile1 = createSourceFile(targetDir, "Test.java", source1);
		List<File> sourceFiles = Collections.singletonList(sourceFile1.toFile());
		EclipseFileManager fileManager = new EclipseFileManager(null, null);
		Iterable<? extends JavaFileObject> compilationUnits = fileManager.getJavaFileObjectsFromFiles(sourceFiles);
		List<String> optionList = List.of("-verbose", "-17");

		CompilationTask task1 =
			new EclipseCompiler().getTask(
				new PrintWriter(System.out),
				fileManager, // using 'fileManager' directly works
				null,
				optionList,
				null,
				compilationUnits
			);

		assertTrue("Compilation 1 failed", task1.call());

		// ********************************************************************************
		// 					Compile second source file with classpath
		// ********************************************************************************

		String source2 = """
			package de.tk.foo.test;

			import de.tk.foo.Test;

			// This class might cause false-positive collision with package "de.tk.foo.test" present in classpath
			// on case insensitive file systems.
			public class Foo {
				private Test test = new Test();

				@Override
				public String toString() {
					return test.toString();
				}
			}""";

		Path tempPath = Paths.get(tempDir);
		Path sourceFile2 = createSourceFile(tempPath, "Foo.java", source2);
		Path clsDir = tempPath.resolve(classes);

		sourceFiles = Collections.singletonList(sourceFile2.toFile());
		compilationUnits = fileManager.getJavaFileObjectsFromFiles(sourceFiles);

		optionList = new ArrayList<>(optionList); // Create a mutable list
		optionList.add("-classpath");
		optionList.add(clsDir.toString());

		CompilationTask task2 =
			new EclipseCompiler().getTask(
				new PrintWriter(System.out),
				new MyFileManager(fileManager), // using 'fileManager' directly works, but MyFileManager does not
				null,
				optionList,
				null,
				compilationUnits
			);

		assertTrue("Compilation 2 failed", task2.call());

		// ********************************************************************************
		// 										Cleanup
		// ********************************************************************************

		Files.walk(clsDir)
			.sorted(Comparator.reverseOrder())
			.map(Path::toFile)
			.forEach(File::delete);

		assertTrue("Delete failed", Files.deleteIfExists(tempPath.resolve("Foo.class")));
		assertFalse("Delete failed", Files.exists(sourceFile1));
		assertTrue("Delete failed", Files.deleteIfExists(sourceFile2));
	}

	/**
	 * Creates a (source) file in the given directory with content.
	 * @param dir Target directory
	 * @param fileName Name of new file
	 * @param content Content of the file
	 * @return Created file
	 * @throws IOException If I/O failure
	 */
	private Path createSourceFile(Path dir, String fileName, String content) throws IOException {
		Path file = dir.resolve(fileName);

		try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
			writer.write(content);
			writer.flush();
		}
		return file;
	}

	/**
	 * Class files, smaller or larger than a stream buffer, are written whole to the stream of their JavaFileObject,
	 * which is closed, whether the stream comes from the Eclipse file manager or from a file object of the client.
	 */
	public void testClassFileOutputStream() throws IOException, ClassFormatException {
		Path directory = Files.createTempDirectory("CompilerToolTests");
		try {
			Path small = directory.resolve("Small.java");
			Files.writeString(small, "package p;\npublic class Small {}\n");
			StringBuilder big = new StringBuilder("package p;\npublic class Big {\n");
			for (int i = 0; i < 500; i++) {
				big.append("\tpublic String m").append(i).append("() { return \"value").append(i).append("\"; }\n");
			}
			Path bigSource = directory.resolve("Big.java");
			Files.writeString(bigSource, big.append("}\n"));
			Path bin = Files.createDirectories(directory.resolve("bin"));

			Map<String, ByteArrayOutputStream> streams = new HashMap<>();
			Map<String, byte[]> closed = new HashMap<>(); // content when the stream was closed
			try (StandardJavaFileManager manager = compiler.getStandardFileManager(null, Locale.ROOT, StandardCharsets.UTF_8)) {
				Iterable<? extends JavaFileObject> units = manager.getJavaFileObjectsFromFiles(List.of(small.toFile(), bigSource.toFile()));
				assertTrue(compiler.getTask(null, manager, null, List.of("-d", bin.toString()), null, units).call());

				JavaFileManager inMemory = new ForwardingJavaFileManager<>(manager) {
					@Override
					public JavaFileObject getJavaFileForOutput(Location location, String name, Kind kind, FileObject sibling) {
						String className = name.replace('/', '.'); // ECJ passes binary names with slashes
						return new SimpleJavaFileObject(URI.create("mem:///" + name.replace('.', '/') + kind.extension), kind) {
							@Override
							public OutputStream openOutputStream() {
								ByteArrayOutputStream stream = new ByteArrayOutputStream() {
									@Override
									public synchronized void write(byte[] b, int off, int len) {
										assertFalse("written after close", closed.containsKey(className));
										super.write(b, off, len);
									}
									@Override
									public void close() {
										closed.put(className, toByteArray());
									}
								};
								streams.put(className, stream);
								return stream;
							}
						};
					}
				};
				assertTrue(compiler.getTask(null, inMemory, null, List.of(), null, units).call());
			}
			assertEquals(Set.of("p.Small", "p.Big"), streams.keySet());
			assertEquals(streams.keySet(), closed.keySet());
			for (String className : streams.keySet()) {
				String fileName = className.replace('.', '/') + ".class";
				byte[] written = Files.readAllBytes(bin.resolve(fileName));
				assertTrue(className, Arrays.equals(written, closed.get(className)));
				ClassFileReader reader = new ClassFileReader(written, fileName.toCharArray());
				assertEquals(className.replace('.', '/'), new String(reader.getName()));
			}
			assertTrue("smaller than a buffer", Files.size(bin.resolve("p/Small.class")) < 8192);
			assertTrue("larger than a buffer", Files.size(bin.resolve("p/Big.class")) > 8192);
		} finally {
			try (Stream<Path> paths = Files.walk(directory)) {
				paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
			}
		}
	}

	/**
	 * This class is used for the test {@link #testCompilerOneClassWithPackageCollision()
	 * testCompilerOneClassWithPackageCollision}.
	 */
	class MyFileManager extends ForwardingJavaFileManager<StandardJavaFileManager> {
		protected MyFileManager(StandardJavaFileManager fileManager) {
			super(fileManager);
		}
	}

	public void testPackageEnclosedElementsSkipLocalAndAnonymousClassFiles() throws IOException {
		Path root = Files.createTempDirectory("enclosed");
		try {
			checkPackageEnclosedElements(root);
		} finally {
			try (Stream<Path> paths = Files.walk(root)) {
				paths.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
			}
		}
	}

	private void checkPackageEnclosedElements(Path root) throws IOException {
		Path broken = root.resolve("broken");
		Path v2 = root.resolve("v2");
		compileSource(root, "v1/lib/A.java",
				"package lib;\n" +
				"public class A {\n" +
				"	public <T> Object m() { return new java.util.ArrayList<T>() {}; }\n" +
				"}\n", broken);
		compileSource(root, "v2/lib/A.java",
				"package lib;\n" +
				"public class A {\n" +
				"	public Object m() { return null; }\n" +
				"}\n", v2);
		Files.copy(v2.resolve("lib/A.class"), broken.resolve("lib/A.class"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		compileSource(root, "src/lib2/B.java",
				"package lib2;\n" +
				"public class B {\n" +
				"	public class Member {}\n" +
				"	public static class Nested { enum State { X { void f() {} }, Y; void f() {} } }\n" +
				"	enum E { ONE { }, TWO }\n" +
				"	Runnable r = new Runnable() { public void run() { class Local {} } };\n" +
				"	void m() { class Local2 {} Object o = new Object() {}; }\n" +
				"}\n" +
				"class Top$Dollar {}\n", broken);
		Map<String, List<String>> enclosed = enclosedElements(root, Arrays.asList("-proc:only", "-classpath", broken.toString()), "lib", "lib2");
		assertEquals("[A]", String.valueOf(enclosed.get("lib")));
		assertEquals("[B, Top$Dollar]", String.valueOf(enclosed.get("lib2")));
	}

	public void testPackageEnclosedElementsKeepSourceTypeNamedLikeAnonymousClassFile() throws IOException {
		Path root = Files.createTempDirectory("enclosed");
		try {
			Path classes = root.resolve("classes");
			compileSource(root, "src/lib/B.java",
					"package lib;\n" +
					"public class B {\n" +
					"	Object o = new Object() {};\n" +
					"}\n", classes);
			Path sources = root.resolve("sourcepath");
			Path source = sources.resolve("lib/B$1.java");
			Files.createDirectories(source.getParent());
			Files.writeString(source, "package lib;\npublic class B$1 {}\n");
			Map<String, List<String>> enclosed = enclosedElements(root,
					Arrays.asList("-proc:only", "-sourcepath", sources.toString(), "-classpath", classes.toString()), "lib");
			assertEquals("[B, B$1]", String.valueOf(enclosed.get("lib")));
		} finally {
			try (Stream<Path> paths = Files.walk(root)) {
				paths.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
			}
		}
	}

	private Map<String, List<String>> enclosedElements(Path root, List<String> options, String... packages) throws IOException {
		Path q = root.resolve("q/Q.java");
		Files.createDirectories(q.getParent());
		Files.writeString(q, "package q;\nclass Q {}\n");
		Map<String, List<String>> enclosed = new HashMap<>();
		javax.annotation.processing.Processor processor = new javax.annotation.processing.AbstractProcessor() {
			@Override
			public Set<String> getSupportedAnnotationTypes() {
				return Collections.singleton("*");
			}
			@Override
			public SourceVersion getSupportedSourceVersion() {
				return SourceVersion.latestSupported();
			}
			@Override
			public boolean process(Set<? extends javax.lang.model.element.TypeElement> annotations, javax.annotation.processing.RoundEnvironment roundEnv) {
				if (!roundEnv.processingOver()) {
					for (String name : packages) {
						enclosed.put(name, this.processingEnv.getElementUtils().getPackageElement(name).getEnclosedElements().stream()
								.map(e -> e.getSimpleName().toString()).sorted().collect(Collectors.toList()));
					}
				}
				return false;
			}
		};
		try (StandardJavaFileManager manager = this.compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset())) {
			StringWriter out = new StringWriter();
			CompilationTask task = this.compiler.getTask(out, manager, null, options, null, manager.getJavaFileObjects(q.toFile()));
			task.setProcessors(Collections.singletonList(processor));
			assertTrue("Compilation failed: " + out, task.call());
		}
		return enclosed;
	}

	private void compileSource(Path root, String relativePath, String contents, Path output) throws IOException {
		Path source = root.resolve(relativePath);
		Files.createDirectories(source.getParent());
		Files.writeString(source, contents);
		Files.createDirectories(output);
		try (StandardJavaFileManager manager = this.compiler.getStandardFileManager(null, Locale.getDefault(), Charset.defaultCharset())) {
			StringWriter out = new StringWriter();
			CompilationTask task = this.compiler.getTask(out, manager, null, Arrays.asList("-d", output.toString(), "-proc:none"),
					null, manager.getJavaFileObjects(source.toFile()));
			assertTrue("Compilation failed: " + out, task.call());
		}
	}

	/**
	 * A problem of no compilation unit (here a type that annotation processing needs and the class path misses) gives a
	 * diagnostic without source: getSource() must return null, not throw a NullPointerException (Maven calls it for
	 * every diagnostic, and the exception failed the build: HikariCP, Spring Data JPA).
	 */
	public void testDiagnosticWithoutSource() throws IOException {
		Path directory = Files.createTempDirectory("diagnostic");
		try {
			Path libSource = directory.resolve("libsrc/lib");
			Files.createDirectories(libSource);
			Files.writeString(libSource.resolve("Base.java"), "package lib;\npublic class Base extends RuntimeException {}\n");
			Files.writeString(libSource.resolve("Sub.java"), "package lib;\npublic class Sub extends Base {}\n");
			Path lib = directory.resolve("lib");
			Files.createDirectories(lib);
			try (StandardJavaFileManager manager = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
				assertTrue(compiler.getTask(ignoreOutput(), manager, null, List.of("-d", lib.toString()), null,
						manager.getJavaFileObjects(libSource.resolve("Base.java").toFile(), libSource.resolve("Sub.java").toFile())).call());
			}
			Files.delete(lib.resolve("lib/Base.class")); // lib.Sub misses its superclass
			Path source = directory.resolve("src/p/Y.java");
			Files.createDirectories(source.getParent());
			Files.writeString(source, "package p;\npublic class Y {\n\tvoid f() throws lib.Sub {}\n}\n");
			javax.annotation.processing.Processor processor = new javax.annotation.processing.AbstractProcessor() {
				@Override
				public Set<String> getSupportedAnnotationTypes() {
					return Set.of("*");
				}
				@Override
				public SourceVersion getSupportedSourceVersion() {
					return SourceVersion.latestSupported();
				}
				@Override
				public boolean process(Set<? extends javax.lang.model.element.TypeElement> annotations,
						javax.annotation.processing.RoundEnvironment roundEnv) {
					for (javax.lang.model.element.Element type : roundEnv.getRootElements()) {
						for (javax.lang.model.element.Element member : type.getEnclosedElements()) {
							if (member instanceof javax.lang.model.element.ExecutableElement method) {
								for (javax.lang.model.type.TypeMirror thrown : method.getThrownTypes()) {
									this.processingEnv.getTypeUtils().directSupertypes(thrown);
								}
							}
						}
					}
					return false;
				}
			};
			List<String> withoutSource = new ArrayList<>();
			DiagnosticListener<JavaFileObject> listener = diagnostic -> {
				if (diagnostic.getSource() == null) {
					withoutSource.add(diagnostic.getMessage(Locale.ROOT));
				}
			};
			try (StandardJavaFileManager manager = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
				CompilationTask task = compiler.getTask(ignoreOutput(), manager, listener,
						List.of("-d", directory.resolve("bin").toString(), "-classpath", lib.toString()), null,
						manager.getJavaFileObjects(source.toFile()));
				task.setProcessors(List.of(processor));
				task.call();
			}
			assertTrue(withoutSource.toString(), withoutSource.stream().anyMatch(message -> message.contains("lib.Base")));
		} finally {
			try (Stream<Path> paths = Files.walk(directory)) {
				paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
			}
		}
	}

	/**
	 * Filer.getResource gives what javac gives: for a file that does not exist, a file object in an output location
	 * (the JBoss Logging processor reads its translations from CLASS_OUTPUT this way) and a FileNotFoundException in an
	 * input location, also in one that has no path (SOURCE_PATH without -sourcepath), not an IllegalArgumentException.
	 */
	public void testFilerGetResourceOfAMissingFile() throws IOException {
		// with -s, and without it: the generated sources then go to the class output
		for (boolean sourceOutput : new boolean[] { true, false }) {
			Map<StandardLocation, String> eclipse = getResourceOfAMissingFile(compiler, true, sourceOutput);
			assertEquals("file object", eclipse.get(StandardLocation.CLASS_OUTPUT));
			assertEquals("file object", eclipse.get(StandardLocation.SOURCE_OUTPUT));
			assertEquals("FileNotFoundException", eclipse.get(StandardLocation.SOURCE_PATH));
			assertEquals("FileNotFoundException", eclipse.get(StandardLocation.CLASS_PATH));
			JavaCompiler systemCompiler = ToolProvider.getSystemJavaCompiler();
			if (systemCompiler != null) {
				assertEquals("-s " + sourceOutput, getResourceOfAMissingFile(systemCompiler, true, sourceOutput), eclipse);
			}
		}
	}

	/**
	 * Without any output directory (neither -d nor -s), Filer.getResource throws a FileNotFoundException for the output
	 * locations, which processors expect. This differs from javac on purpose: javac resolves the file against the
	 * current directory.
	 */
	public void testFilerGetResourceWithoutOutputDirectory() throws IOException {
		Map<StandardLocation, String> eclipse = getResourceOfAMissingFile(compiler, false, false);
		assertEquals("FileNotFoundException", eclipse.get(StandardLocation.CLASS_OUTPUT));
		assertEquals("FileNotFoundException", eclipse.get(StandardLocation.SOURCE_OUTPUT));
	}

	private Map<StandardLocation, String> getResourceOfAMissingFile(JavaCompiler javaCompiler, boolean classOutput,
			boolean sourceOutput) throws IOException {
		Path directory = Files.createTempDirectory("filer");
		try {
			Path source = directory.resolve("src/p/X.java");
			Files.createDirectories(source.getParent());
			Files.writeString(source, "package p;\npublic class X {}\n");
			Files.createDirectories(directory.resolve("bin"));
			Files.createDirectories(directory.resolve("gen"));
			Map<StandardLocation, String> results = new HashMap<>();
			javax.annotation.processing.Processor processor = new javax.annotation.processing.AbstractProcessor() {
				@Override
				public Set<String> getSupportedAnnotationTypes() {
					return Set.of("*");
				}
				@Override
				public SourceVersion getSupportedSourceVersion() {
					return SourceVersion.latestSupported();
				}
				@Override
				public boolean process(Set<? extends javax.lang.model.element.TypeElement> annotations,
						javax.annotation.processing.RoundEnvironment roundEnv) {
					if (!results.isEmpty()) {
						return false;
					}
					for (StandardLocation location : new StandardLocation[] { StandardLocation.CLASS_OUTPUT,
							StandardLocation.SOURCE_OUTPUT, StandardLocation.SOURCE_PATH, StandardLocation.CLASS_PATH }) {
						try {
							this.processingEnv.getFiler().getResource(location, "", "missing.txt");
							results.put(location, "file object");
						} catch (IOException | RuntimeException e) {
							results.put(location, e.getClass().getSimpleName());
						}
					}
					return false;
				}
			};
			try (StandardJavaFileManager manager = javaCompiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
				List<String> options = new ArrayList<>(List.of("-classpath", directory.resolve("bin").toString()));
				if (classOutput) {
					options.addAll(List.of("-d", directory.resolve("bin").toString()));
				}
				if (sourceOutput) {
					options.addAll(List.of("-s", directory.resolve("gen").toString()));
				}
				CompilationTask task = javaCompiler.getTask(ignoreOutput(), manager, null, options, null,
						manager.getJavaFileObjects(source.toFile()));
				task.setProcessors(List.of(processor));
				assertTrue("compilation failed", task.call());
			}
			return results;
		} finally {
			try (Stream<Path> paths = Files.walk(directory)) {
				paths.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
			}
		}
	}

	/**
	 * A location that has no path has no file, as with javac's file manager.
	 */
	public void testFileForInputOfALocationWithoutPath() throws IOException {
		try (EclipseFileManager manager = new EclipseFileManager(null, null)) {
			assertNull(manager.getLocation(StandardLocation.SOURCE_PATH));
			assertNull(manager.getFileForInput(StandardLocation.SOURCE_PATH, "p", "missing.txt"));
			assertNull(manager.getJavaFileForInput(StandardLocation.SOURCE_PATH, "p.Missing", Kind.SOURCE));
		}

	}

	/*
	 * Clean up the compiler
	 */
	public void testCleanUp() {
		compiler = null;
	}
}
