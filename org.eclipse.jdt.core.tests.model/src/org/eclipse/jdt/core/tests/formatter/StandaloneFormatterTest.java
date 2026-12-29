/*******************************************************************************
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.jdt.core.tests.formatter;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;
import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.Platform;

public class StandaloneFormatterTest extends TestCase {

	public static Test suite() {
		return new TestSuite(StandaloneFormatterTest.class);
	}

	public void testWithoutWorkspaceOrOSGi() throws Exception {
		runProbe(false);
	}

	public void testRewriteWithoutWorkspace() throws Exception {
		// Eclipse Text's tracing activator still needs the OSGi API until
		// eclipse-platform/eclipse.platform.ui#4712 is available.
		runProbe(true);
	}

	private void runProbe(boolean rewrite) throws Exception {
		List<String> classpath = new ArrayList<>();
		for (String bundle : List.of("org.eclipse.jdt.core.tests.model", "org.eclipse.jdt.core",
				"org.eclipse.jdt.core.compiler.batch", "org.eclipse.equinox.common", "org.eclipse.core.jobs",
				"org.eclipse.text")) {
			addBundle(classpath, bundle);
		}
		if (rewrite) {
			addBundle(classpath, "org.eclipse.osgi");
		}
		String java = Path.of(System.getProperty("java.home"), "bin",
				Platform.OS_WIN32.equals(Platform.getOS()) ? "java.exe" : "java").toString();
		List<String> command = new ArrayList<>(List.of(java, "-cp", String.join(File.pathSeparator, classpath),
				StandaloneFormatterProbe.class.getName()));
		if (rewrite) {
			command.add("rewrite");
		}
		Path log = Files.createTempFile("standalone-formatter", ".log");
		Process process = null;
		try {
			process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
			assertTrue("Standalone formatter timed out", process.waitFor(120, TimeUnit.SECONDS));
			assertEquals(Files.readString(log), 0, process.exitValue());
		} finally {
			if (process != null && process.isAlive()) {
				process.destroyForcibly().waitFor();
			}
			Files.deleteIfExists(log);
		}
	}

	private static void addBundle(List<String> classpath, String name) throws Exception {
		File bundle = FileLocator.getBundleFileLocation(Platform.getBundle(name)).orElseThrow();
		if (bundle.isDirectory()) {
			// PDE and Tycho use different build-output directories.
			for (String path : List.of("bin", "target/classes")) {
				File classes = new File(bundle, path);
				if (classes.isDirectory()) {
					classpath.add(classes.getAbsolutePath());
				}
			}
		}
		classpath.add(bundle.getAbsolutePath());
	}
}
