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
package org.eclipse.jdt.core.tests.model;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.TreeSet;
import junit.framework.Test;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.search.IJavaSearchConstants;
import org.eclipse.jdt.core.search.IJavaSearchScope;
import org.eclipse.jdt.core.search.SearchEngine;
import org.eclipse.jdt.core.search.SearchPattern;
import org.eclipse.jdt.core.search.TypeNameRequestor;
import org.eclipse.jdt.internal.compiler.util.SimpleLookupTable;
import org.eclipse.jdt.internal.core.JavaModelManager;
import org.eclipse.jdt.internal.core.search.indexing.IndexManager;

/**
 * Tests that a source edit does not replace a saved index whose file is missing
 * by an index that holds only the edited file.
 */
public class IndexMissingFileOnUpdateTests extends ModifyingResourceTests {

	private static final String PROJECT = "IdxMissingFile";

	private static final Set<String> ALL_TYPES = Set.of("p.A", "p.B", "p.C");

	private IJavaProject project;

	private IndexManager indexManager;

	public static Test suite() {
		return buildModelTestSuite(IndexMissingFileOnUpdateTests.class, BYTECODE_DECLARATION_ORDER);
	}

	public IndexMissingFileOnUpdateTests(String name) {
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
	}

	@Override
	protected void tearDown() throws Exception {
		deleteProject(PROJECT);
		this.indexManager = null;
		super.tearDown();
	}

	/**
	 * The index state is SAVED, its file is missing and the first event is an edit,
	 * not a search. The index must be rebuilt, so that the types that were not
	 * edited are still found.
	 */
	public void testEditWhileSavedIndexFileIsMissing_rebuildsIndex() throws Exception {
		simulateIndexManagerRestart();
		assertEquals("precondition: index state after the restart", IndexManager.SAVED_STATE, indexState());
		deleteIndexFile();

		changeFile("A.java", "package p;\npublic class A { int f; }\n");
		settleAndSave();
		assertTypes("index after an edit while its file was missing", ALL_TYPES);

		simulateIndexManagerRestart();
		assertEquals("the rebuilt index was saved", IndexManager.SAVED_STATE, indexState());
		settle();
		assertTypes("same index after a restart", ALL_TYPES);
	}

	/**
	 * Control: the index file exists. The edit must only update the index, not
	 * rebuild it. The indexer is disabled so that the state set by the edit can be
	 * read before a job runs.
	 */
	public void testEditWhileSavedIndexFileExists_updatesIndex() throws Exception {
		simulateIndexManagerRestart();
		assertEquals("precondition: index state after the restart", IndexManager.SAVED_STATE, indexState());

		disableIndexer();
		try {
			changeFile("A.java", "package p;\npublic class A { int f; }\n");
			assertEquals("index state after an edit with an existing index file", IndexManager.UPDATING_STATE,
					indexState());
		} finally {
			enableIndexer();
		}
		settleAndSave();
		assertTypes("index after an edit", ALL_TYPES);
	}

	/**
	 * Control: the index is cached and its file is missing (healing a cached index
	 * is not part of this behavior). The edit must only update the index, not
	 * rebuild it.
	 */
	public void testEditWhileCachedIndexFileIsMissing_updatesIndex() throws Exception {
		simulateIndexManagerRestart();
		assertNotNull("index cached by a search", this.indexManager.getIndex(this.project.getPath(), true, false));
		deleteIndexFile();

		disableIndexer();
		try {
			changeFile("A.java", "package p;\npublic class A { int f; }\n");
			assertEquals("index state after an edit with a cached index", IndexManager.UPDATING_STATE, indexState());
		} finally {
			enableIndexer();
		}
		settle();
	}

	/**
	 * As above. The edit adds a type: the new type and the types that were not
	 * edited are all found.
	 */
	public void testEditAddingTypeWhileSavedIndexFileIsMissing_findsNewAndOtherTypes() throws Exception {
		simulateIndexManagerRestart();
		assertEquals("precondition: index state after the restart", IndexManager.SAVED_STATE, indexState());
		deleteIndexFile();

		changeFile("A.java", "package p;\npublic class A {}\nclass ANew {}\n");
		settleAndSave();

		Set<String> expected = new TreeSet<>(ALL_TYPES);
		expected.add("p.ANew");
		assertTypes("index after an edit that adds a type while its file was missing", expected);
	}

	/**
	 * Control: the first event is a search. The missing file is detected there and
	 * the index is rebuilt.
	 */
	public void testSearchWhileSavedIndexFileIsMissing_rebuildsIndex() throws Exception {
		simulateIndexManagerRestart();
		deleteIndexFile();

		settle(); // its first search is the one that rebuilds the index

		assertTypes("first search after a restart without the index file", ALL_TYPES);
	}

	// --- helpers ---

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

	/**
	 * Drops all cached indexes and reads the index states from disk, as a restart
	 * does. The queue is drained first without a search (a search would rebuild an
	 * index in state UNKNOWN). The pending write of {@code savedIndexNames.txt} is
	 * awaited, since a read while a write is pending (which a real start never
	 * sees) drops the first index name.
	 */
	private void simulateIndexManagerRestart() throws Exception {
		this.indexManager.waitForIndex(true, null);
		assertEquals("no queued index job expected before the restart: " + this.indexManager, 0,
				this.indexManager.awaitingJobsCount());
		Object nameRegistry = field(this.indexManager, "nameRegistry");
		Job writeJob = (Job) field(nameRegistry, "writeJob");
		while (field(nameRegistry, "pendingWrite") != null) {
			writeJob.join();
		}
		assertNull("pending write of the saved index names", field(nameRegistry, "pendingWrite"));
		this.indexManager.reset();
	}

	/**
	 * The state of the project index, read as IndexManager reads it (from
	 * savedIndexNames.txt after a reset).
	 */
	private Object indexState() throws Exception {
		Method getIndexStates = IndexManager.class.getDeclaredMethod("getIndexStates");
		getIndexStates.setAccessible(true);
		return ((SimpleLookupTable) getIndexStates.invoke(this.indexManager))
				.get(this.indexManager.computeIndexLocation(this.project.getPath()));
	}

	private void deleteIndexFile() {
		File file = this.indexManager.computeIndexLocation(this.project.getPath()).getIndexFile();
		assertTrue("index file expected: " + file, file.exists());
		assertTrue("could not delete " + file, file.delete());
	}

	private static Object field(Object target, String name) throws Exception {
		Class<?> type = target.getClass();
		while (type != null) {
			try {
				Field field = type.getDeclaredField(name);
				field.setAccessible(true);
				return field.get(target);
			} catch (NoSuchFieldException e) {
				type = type.getSuperclass();
			}
		}
		throw new NoSuchFieldException(name);
	}

	private Set<String> findTypes() throws CoreException {
		Set<String> found = new TreeSet<>();
		IJavaSearchScope scope = SearchEngine.createJavaSearchScope(new IJavaElement[] { this.project },
				IJavaSearchScope.SOURCES);
		new SearchEngine().searchAllTypeNames(null, SearchPattern.R_PATTERN_MATCH, "*".toCharArray(),
				SearchPattern.R_PATTERN_MATCH, IJavaSearchConstants.TYPE, scope, new TypeNameRequestor() {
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
