/*******************************************************************************
 * Copyright (c) 2026 Vector Informatik GmbH and others.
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
 * Tests that an index is rebuilt afresh, not from the existing index file, when the changes that were queued for it
 * got lost.
 */
public class IndexRebuildAfterDiscardedJobsTests extends ModifyingResourceTests {

	private static final String PROJECT = "IdxRebuild";

	private static final String NL = "\n";

	private static final Set<String> ALL_TYPES = Set.of("p.A", "p.B", "p.C");

	private IJavaProject project;

	private IndexManager indexManager;

	public static Test suite() {
		return buildModelTestSuite(IndexRebuildAfterDiscardedJobsTests.class, BYTECODE_DECLARATION_ORDER);
	}

	public IndexRebuildAfterDiscardedJobsTests(String name) {
		super(name);
	}

	@Override
	protected void setUp() throws Exception {
		this.indexDisabledForTest = false;
		super.setUp();
		this.indexManager = JavaModelManager.getIndexManager();
		this.project = createJavaProject(PROJECT, new String[] { "src" }, new String[0], "bin");
		createFolder("/" + PROJECT + "/src/p");
		createFile("/" + PROJECT + "/src/p/A.java", "package p;" + NL + "public class A {}" + NL);
		createFile("/" + PROJECT + "/src/p/B.java", "package p;" + NL + "public class B {}" + NL);
		createFile("/" + PROJECT + "/src/p/C.java", "package p;" + NL + "public class C {}" + NL);
		settleAndSave();
	}

	@Override
	protected void tearDown() throws Exception {
		enableIndexer();
		deleteProject(PROJECT);
		this.indexManager = null;
		super.tearDown();
	}

	/**
	 * An edit of A is queued when the session ends. A save of the index before (in a real session the idle save) made
	 * the index file newer than A.java. The next session must still index the edit.
	 */
	public void testRestartAfterDiscardedEdit_indexesTheEdit() throws Exception {
		changeFile("B.java", "package p;" + NL + "public class B { int f; }" + NL);
		settle(); // B may be changed in memory only (an idle save can already have written it)

		disableIndexer();
		changeFile("A.java", "package p;" + NL + "public class A {}" + NL + "class ANew {}" + NL); // queued, not indexed
		this.indexManager.saveIndexes(); // merges B: the index file is now newer than A.java
		// Instead of waiting for the file system time resolution, put the date of A.java back. setLastModified does
		// not refresh the resource tree, so no new index job is queued that would hide the defect.
		File sourceFile = getFile("/" + PROJECT + "/src/p/A.java").getLocation().toFile();
		assertTrue("could not set the date of " + sourceFile,
				sourceFile.setLastModified(indexFile().lastModified() - 10_000));
		assertTrue("precondition: index file newer than A.java", indexFile().lastModified() > sourceFile.lastModified());
		this.indexManager.discardJobs(PROJECT); // as on shutdown: drops the queued edit of A
		enableIndexer();
		simulateIndexManagerRestart();
		// An index that is not in savedIndexNames.txt has no state: IndexManager treats it as UNKNOWN.
		assertFalse("precondition: index state after the restart: " + indexState(),
				IndexManager.SAVED_STATE.equals(indexState()));

		settle(); // the first search rebuilds the index
		Set<String> expected = new TreeSet<>(ALL_TYPES);
		expected.add("p.ANew");
		assertTypes("index rebuilt after the queued edit was discarded", expected);
	}

	/**
	 * As {@link #testRestartAfterDiscardedEdit_indexesTheEdit()}, but the first access to the index after the restart is
	 * another edit, not a search. That request takes a different path into the rebuild.
	 */
	public void testRestartAfterDiscardedEdit_nextEditIsFirstAccess_indexesBothEdits() throws Exception {
		changeFile("B.java", "package p;" + NL + "public class B { int f; }" + NL);
		settle();

		disableIndexer();
		changeFile("A.java", "package p;" + NL + "public class A {}" + NL + "class ANew {}" + NL);
		this.indexManager.saveIndexes();
		File sourceFile = getFile("/" + PROJECT + "/src/p/A.java").getLocation().toFile();
		assertTrue("could not set the date of " + sourceFile,
				sourceFile.setLastModified(indexFile().lastModified() - 10_000));
		assertTrue("precondition: index file newer than A.java", indexFile().lastModified() > sourceFile.lastModified());
		this.indexManager.discardJobs(PROJECT);
		enableIndexer();
		simulateIndexManagerRestart();
		assertFalse("precondition: index state after the restart: " + indexState(),
				IndexManager.SAVED_STATE.equals(indexState()));

		changeFile("C.java", "package p;" + NL + "public class C {}" + NL + "class CNew {}" + NL);
		settle();
		Set<String> expected = new TreeSet<>(ALL_TYPES);
		expected.add("p.ANew");
		expected.add("p.CNew");
		assertTypes("index rebuilt when an edit was the first access after the restart", expected);
	}

	/**
	 * Control: the saved index of a clean session is trustworthy. After a restart it is read again, not rebuilt.
	 */
	public void testRestartWithSavedIndex_reusesTheIndexFile() throws Exception {
		// A rebuild would write a new index file. A fixed old date makes that visible without waiting.
		long oldDate = indexFile().lastModified() - 100_000;
		assertTrue("could not set the date of the index file", indexFile().setLastModified(oldDate));
		simulateIndexManagerRestart();
		assertEquals("precondition: index state after the restart", IndexManager.SAVED_STATE, indexState());

		settle();
		assertTypes("index read after the restart", ALL_TYPES);
		assertEquals("index file expected to be reused, not rewritten", oldDate, indexFile().lastModified());
	}

	// --- helpers ---

	private void changeFile(String name, String content) throws CoreException {
		IFile file = getFile("/" + PROJECT + "/src/p/" + name);
		file.setContents(content.getBytes(), IResource.FORCE, new NullProgressMonitor());
	}

	/** Waits until the indexer is idle. Twice, since the first search may only request a rebuild. */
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
	 * Drops all cached indexes and reads the index states from disk, as a restart does. The queue is drained first
	 * without a search (a search would rebuild an index in state UNKNOWN). The pending write of
	 * {@code savedIndexNames.txt} is awaited, since a read while a write is pending (which a real start never sees)
	 * drops the first index name.
	 */
	private void simulateIndexManagerRestart() throws Exception {
		this.indexManager.waitForIndex(true, null);
		assertEquals("no queued index job expected before the restart: " + this.indexManager, 0,
				this.indexManager.awaitingJobsCount());
		Object nameRegistry = field(this.indexManager, "nameRegistry");
		Job writeJob = (Job) field(nameRegistry, "writeJob");
		for (int i = 0; i < 200 && field(nameRegistry, "pendingWrite") != null; i++) {
			writeJob.join(50, null);
		}
		assertNull("pending write of the saved index names", field(nameRegistry, "pendingWrite"));
		this.indexManager.reset();
	}

	/** The state of the project index, read as IndexManager reads it (from savedIndexNames.txt after a reset). */
	private Object indexState() throws Exception {
		Method getIndexStates = IndexManager.class.getDeclaredMethod("getIndexStates");
		getIndexStates.setAccessible(true);
		return ((SimpleLookupTable) getIndexStates.invoke(this.indexManager))
				.get(this.indexManager.computeIndexLocation(this.project.getPath()));
	}

	private File indexFile() {
		return this.indexManager.computeIndexLocation(this.project.getPath()).getIndexFile();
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
