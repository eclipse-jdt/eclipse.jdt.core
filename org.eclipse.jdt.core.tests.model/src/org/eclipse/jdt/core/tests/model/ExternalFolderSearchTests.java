/*******************************************************************************
 * Copyright (c) 2026 vogella GmbH and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Lars Vogel - initial API and implementation
 *******************************************************************************/
package org.eclipse.jdt.core.tests.model;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import junit.framework.Test;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IWorkspaceRunnable;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.ILogListener;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.JavaModelException;
import org.eclipse.jdt.core.search.IJavaSearchConstants;
import org.eclipse.jdt.core.search.IJavaSearchScope;
import org.eclipse.jdt.core.search.SearchEngine;
import org.eclipse.jdt.core.search.SearchMatch;
import org.eclipse.jdt.core.search.SearchParticipant;
import org.eclipse.jdt.core.search.SearchPattern;
import org.eclipse.jdt.core.search.SearchRequestor;
import org.eclipse.jdt.internal.core.ExternalFoldersManager;
import org.eclipse.jdt.internal.core.JavaModelManager;
import org.eclipse.jdt.internal.core.search.indexing.IndexManager;
import org.eclipse.jdt.internal.core.search.matching.JavaSearchNameEnvironment;

/**
 * Tests that sources are resolved with an external class folder whose linked folder is still to be created.
 */
public class ExternalFolderSearchTests extends ModifyingResourceTests {

	private static final IPath CONTAINER = new Path("org.eclipse.jdt.core.tests.model.TEST_CONTAINER");

	private final List<String> logged = new CopyOnWriteArrayList<>();
	private final ILogListener errorListener = new ILogListener() {
		@Override
		public void logging(IStatus status, String plugin) {
			ExternalFolderSearchTests.this.logged.add(status.toString());
		}
	};
	private final ExternalFoldersManager foldersManager = JavaModelManager.getExternalManager();
	private IJavaProject project;
	private IPath folder;

	public static Test suite() {
		return buildModelTestSuite(ExternalFolderSearchTests.class);
	}

	public ExternalFolderSearchTests(String name) {
		super(name);
	}

	@Override
	protected void setUp() throws Exception {
		this.indexDisabledForTest = false;
		super.setUp();
		ContainerInitializer.setInitializer(null);
		this.project = createJavaProject("P", new String[] { "src" }, new String[] { "JCL18_LIB" }, "bin", "1.8");
		setContainer();
		addClasspathEntry(this.project, JavaCore.newContainerEntry(CONTAINER));
		createFolder("/P/src/p");
		createFile("/P/src/p/X.java", "package p;\npublic class X {\n	lib.F f = () -> {};\n}\n");
		String path = getExternalResourcePath("com.lib_1.0.0." + getName());
		org.eclipse.jdt.core.tests.util.Util.createClassFolder(
				new String[] { "lib/F.java", "package lib;\npublic interface F {\n	void run();\n}\n" }, path, "1.8");
		this.folder = new Path(path);
		waitUntilIndexesReady();
		Platform.addLogListener(this.errorListener);
	}

	@Override
	protected void tearDown() throws Exception {
		Platform.removeLogListener(this.errorListener);
		deleteProject("P");
		deleteExternalResource(this.folder.lastSegment());
		super.tearDown();
	}

	public void testIndexBeforeLinkIsCreated() throws Exception {
		whileLinkIsMissing(this::index);

		assertEquals(List.of(), this.logged);
		assertEquals(List.of("X.java"), searchImplementationsOfLambda());
	}

	public void testIndexBeforeLinkIsCreatedWithModules() throws Exception {
		this.project.setOption(JavaCore.COMPILER_COMPLIANCE, JavaCore.VERSION_9);
		whileLinkIsMissing(this::index);

		assertEquals(List.of(), this.logged);
		assertEquals(List.of("X.java"), searchImplementationsOfLambda());
	}

	/** The linked folder exists before its members are known. */
	public void testResolveWhileLinkIsCreated() throws Exception {
		List<Boolean> found = new ArrayList<>();
		IProgressMonitor monitor = new NullProgressMonitor() {
			@Override
			public boolean isCanceled() { // called repeatedly while the link is created
				IFolder link = getLink();
				try {
					if (link.exists() && link.members().length == 0) {
						found.add(isTypeFound());
					}
				} catch (CoreException e) {
					throw new IllegalStateException(e);
				}
				return false;
			}
		};
		whileLinkIsMissing(() -> this.foldersManager.createLinkFolder(this.folder, false, monitor));

		assertFalse("The folder should have been seen without its members", found.isEmpty());
		assertFalse("The type should be found at any time", found.contains(false));
		assertTrue("The type should be found once the link is created", isTypeFound());
	}

	private boolean isTypeFound() {
		return new JavaSearchNameEnvironment(this.project, null).findType("F".toCharArray(), new char[][] { "lib".toCharArray() }) != null;
	}

	private interface Action {
		void run() throws CoreException;
	}

	/** Runs the action while another thread that adds the external folder to the classpath cannot create the link yet. */
	private void whileLinkIsMissing(Action action) throws Exception {
		CompletableFuture<?>[] setContainer = new CompletableFuture[1];
		getWorkspace().run(new IWorkspaceRunnable() {
			@Override
			public void run(IProgressMonitor monitor) throws CoreException {
				setContainer[0] = CompletableFuture.runAsync(ExternalFolderSearchTests.this::addFolderToContainer);
				waitUntil(() -> getLink() != null);
				assertFalse(getLink().exists());
				action.run();
			}
		}, null);
		setContainer[0].get(60, TimeUnit.SECONDS);
		waitUntilIndexesReady();
	}

	void addFolderToContainer() {
		try {
			setContainer(JavaCore.newLibraryEntry(this.folder, null, null));
		} catch (JavaModelException e) {
			throw new IllegalStateException(e);
		}
	}

	private IFolder getLink() {
		return this.foldersManager.getFolder(this.folder);
	}

	private void index() throws CoreException {
		IndexManager indexManager = JavaModelManager.getIndexManager();
		indexManager.addSource(getFile("/P/src/p/X.java"), this.project.getPath(), indexManager.getSourceElementParser(this.project, null));
		waitUntil(() -> indexManager.awaitingJobsCount() == 0);
	}

	private static void waitUntil(BooleanSupplier condition) {
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
		while (!condition.getAsBoolean()) {
			assertTrue("Timeout", System.nanoTime() < end);
			try {
				Thread.sleep(10);
			} catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}
		}
	}

	private void setContainer(IClasspathEntry... entries) throws JavaModelException {
		JavaCore.setClasspathContainer(CONTAINER, new IJavaProject[] { this.project },
				new org.eclipse.jdt.core.IClasspathContainer[] { new ClasspathTests.TestContainer(CONTAINER, entries) }, null);
	}

	private List<String> searchImplementationsOfLambda() throws CoreException {
		List<String> files = new ArrayList<>();
		SearchPattern pattern = SearchPattern.createPattern(this.project.findType("lib.F").getMethod("run", new String[0]), IJavaSearchConstants.DECLARATIONS);
		IJavaSearchScope scope = SearchEngine.createJavaSearchScope(new IJavaElement[] { this.project }, IJavaSearchScope.SOURCES);
		SearchRequestor requestor = new SearchRequestor() {
			@Override
			public void acceptSearchMatch(SearchMatch match) {
				files.add(match.getResource().getName());
			}
		};
		new SearchEngine().search(pattern, new SearchParticipant[] { SearchEngine.getDefaultSearchParticipant() }, scope, requestor, null);
		return files;
	}
}
