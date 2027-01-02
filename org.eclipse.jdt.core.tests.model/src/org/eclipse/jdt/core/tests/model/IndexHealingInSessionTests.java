/*******************************************************************************
 * Copyright (c) 2026 Eclipse contributors and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *******************************************************************************/
package org.eclipse.jdt.core.tests.model;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import junit.framework.Test;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.ILogListener;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.search.IJavaSearchConstants;
import org.eclipse.jdt.core.search.IJavaSearchScope;
import org.eclipse.jdt.core.search.SearchEngine;
import org.eclipse.jdt.core.search.SearchPattern;
import org.eclipse.jdt.core.search.TypeNameRequestor;
import org.eclipse.jdt.internal.core.JavaModelManager;
import org.eclipse.jdt.internal.core.index.Index;
import org.eclipse.jdt.internal.core.search.indexing.IndexManager;

/**
 * Tests that the index manager heals a cached index whose file is gone during
 * the session: the next search finds all types again, and the failure is logged
 * once.
 */
public class IndexHealingInSessionTests extends ModifyingResourceTests {

	private static final String PROJECT = "IdxHeal";

	private static final Set<String> ALL_TYPES = Set.of("p.A", "p.B", "p.C");

	private IJavaProject project;

	private IndexManager indexManager;

	private final List<IStatus> logged = new CopyOnWriteArrayList<>();

	private final ILogListener healLogListener = new ILogListener() {
		@Override
		public void logging(IStatus status, String plugin) {
			if (JavaCore.PLUGIN_ID.equals(status.getPlugin()) && status.getSeverity() >= IStatus.WARNING
					&& status.getMessage().contains(PROJECT)) { // any warning or error about the index of this project
				IndexHealingInSessionTests.this.logged.add(status);
			}
		}
	};

	public static Test suite() {
		return buildModelTestSuite(IndexHealingInSessionTests.class, BYTECODE_DECLARATION_ORDER);
	}

	public IndexHealingInSessionTests(String name) {
		super(name);
	}

	@Override
	protected void setUp() throws Exception {
		this.indexDisabledForTest = false;
		super.setUp();
		this.indexManager = JavaModelManager.getIndexManager();
		this.project = createJavaProject(PROJECT, new String[] { "src" }, new String[0], "bin");
		createFolder("/" + PROJECT + "/src/p");
		createFile("/" + PROJECT + "/src/p/A.java", "package p;\npublic class A {}\n");
		createFile("/" + PROJECT + "/src/p/B.java", "package p;\npublic class B {}\n");
		createFile("/" + PROJECT + "/src/p/C.java", "package p;\npublic class C {}\n");
		settleAndSave();
		log().addLogListener(this.healLogListener);
	}

	@Override
	protected void tearDown() throws Exception {
		log().removeLogListener(this.healLogListener);
		enableIndexer();
		deleteProject(PROJECT);
		this.indexManager = null;
		super.tearDown();
	}

	/**
	 * The index file of a cached index is deleted, as an external actor does. The
	 * first search fails, the index manager rebuilds the index, and the next search
	 * finds all types.
	 */
	public void testIndexFileDeletedDuringSession_nextSearchFindsAllTypes() throws Exception {
		assertTypes("baseline", ALL_TYPES); // the index is cached now
		deleteIndexFile();

		findTypes(); // this search hits the missing file; its result is not defined
		settle();

		assertTypes("search after the index file was deleted", ALL_TYPES);
	}

	/**
	 * After the deletion, an edit and the save of the indexes do not leave the
	 * index in a "needs save" loop: the failure is logged once as a warning, never
	 * as an error, and the index is complete.
	 */
	public void testIndexFileDeletedDuringSession_editAndSaveLogOnlyOnce() throws Exception {
		assertTypes("baseline", ALL_TYPES); // the index is cached now
		deleteIndexFile();

		changeFile("A.java", "package p;\npublic class A { int f; }\n");
		settle();
		// Called directly, instead of waiting for the idle save of the indexer. If the
		// idle save of the indexer
		// runs first, it heals the index instead: the assertions below hold in both
		// orders.
		this.indexManager.saveIndexes();
		settleAndSave();
		this.indexManager.saveIndexes();

		assertEquals("one log entry for the broken index: " + this.logged, 1, this.logged.size());
		assertEquals(IStatus.WARNING, this.logged.get(0).getSeverity());
		assertTypes("search after the edit", ALL_TYPES);
	}

	/**
	 * Two reports of the same broken index produce one log entry and one rebuild.
	 */
	public void testBrokenIndexReportedTwice_logsAndRebuildsOnce() throws Exception {
		assertTypes("baseline", ALL_TYPES); // the index is cached now
		Index index = this.indexManager.getIndex(this.project.getPath(), true, false);
		assertNotNull("cached index expected", index);
		deleteIndexFile();
		disableIndexer(); // the rebuild stays queued, so that the second report meets the same state
		try {
			this.indexManager.handleBrokenIndex(index, new FileNotFoundException("deleted"));
			this.indexManager.handleBrokenIndex(index, new FileNotFoundException("deleted"));

			// a second rebuild would come with a second log entry
			assertEquals("one log entry for two reports: " + this.logged, 1, this.logged.size());
		} finally {
			enableIndexer();
		}
		settle();

		assertTypes("search after the rebuild", ALL_TYPES);
	}

	/**
	 * An index that fails again after its rebuild is not rebuilt again until one
	 * save succeeded: a persistent write failure must not cause an endless rebuild
	 * loop. The caller reports the failure instead.
	 */
	public void testRebuiltIndexFailingAgain_isNotRebuiltAgainBeforeASuccessfulSave() throws Exception {
		assertTypes("baseline", ALL_TYPES); // the index is cached now
		Index first = this.indexManager.getIndex(this.project.getPath(), true, false);
		disableIndexer(); // the rebuild stays queued: no save can succeed yet
		try {
			assertTrue("healed", this.indexManager.handleBrokenIndex(first, new FileNotFoundException("deleted")));
			// What the rebuild job does first: it creates the new index of the container
			Index rebuilt = this.indexManager.getIndex(this.project.getPath(), true, true);
			assertNotNull("rebuilt index expected", rebuilt);
			assertNotSame("a new index object expected", first, rebuilt);

			assertFalse("no second rebuild before a successful save",
					this.indexManager.handleBrokenIndex(rebuilt, new FileNotFoundException("deleted again")));
			assertEquals("one log entry: " + this.logged, 1, this.logged.size());
		} finally {
			enableIndexer();
		}
		settleAndSave(); // the rebuild ends with a successful save
		Index saved = this.indexManager.getIndex(this.project.getPath(), true, false);
		assertTrue("healed again after a successful save",
				this.indexManager.handleBrokenIndex(saved, new FileNotFoundException("deleted a third time")));
		settle();
		assertTypes("search after the last rebuild", ALL_TYPES);
	}

	// --- helpers ---

	private static ILog log() {
		return JavaCore.getPlugin().getLog();
	}

	private void changeFile(String name, String content) throws CoreException {
		IFile file = getFile("/" + PROJECT + "/src/p/" + name);
		file.setContents(content.getBytes(), IResource.FORCE, new NullProgressMonitor());
	}

	/**
	 * Waits until the indexer is idle. Twice, since the first search may only
	 * request a rebuild.
	 */
	private void settle() {
		waitUntilIndexesReady();
		this.indexManager.waitForIndex(true, null);
		waitUntilIndexesReady();
	}

	private void settleAndSave() {
		settle();
		this.indexManager.saveIndexes();
	}

	private void deleteIndexFile() {
		File file = this.indexManager.computeIndexLocation(this.project.getPath()).getIndexFile();
		assertTrue("index file expected: " + file, file.exists());
		assertTrue("could not delete " + file, file.delete());
	}

	private IJavaSearchScope scope() {
		return SearchEngine.createJavaSearchScope(new IJavaElement[] { this.project }, IJavaSearchScope.SOURCES);
	}

	private Set<String> findTypes() throws CoreException {
		Set<String> found = new TreeSet<>();
		new SearchEngine().searchAllTypeNames(null, SearchPattern.R_PATTERN_MATCH, "*".toCharArray(),
				SearchPattern.R_PATTERN_MATCH, IJavaSearchConstants.TYPE, scope(), new TypeNameRequestor() {
					@Override
					public void acceptType(int modifiers, char[] packageName, char[] simpleTypeName,
							char[][] enclosingTypeNames, String path) {
						found.add(new String(packageName) + "." + new String(simpleTypeName));
					}
				}, IJavaSearchConstants.WAIT_UNTIL_READY_TO_SEARCH, null);
		return found;
	}

	private void assertTypes(String situation, Set<String> expected) throws CoreException {
		Set<String> found = findTypes();
		Set<String> missing = new TreeSet<>(expected);
		missing.removeAll(found);
		assertTrue(situation + ": types missing from the index: " + missing + " (found " + found + ")",
				missing.isEmpty());
	}
}
