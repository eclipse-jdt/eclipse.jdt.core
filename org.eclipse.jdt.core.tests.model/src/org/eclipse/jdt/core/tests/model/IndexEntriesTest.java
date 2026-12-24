/*******************************************************************************
 * Copyright (c) 2026 Nolwenn Doucet and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Nolwenn Doucet - initial API and implementation
 *******************************************************************************/
package org.eclipse.jdt.core.tests.model;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;
import org.eclipse.jdt.core.search.SearchPattern;
import org.eclipse.jdt.internal.core.index.EntryResult;
import org.eclipse.jdt.internal.core.index.FileIndexLocation;
import org.eclipse.jdt.internal.core.index.Index;

/**
 * Tests the entries that an {@link Index} answers with while they are in its memory index, once
 * they are saved, and once its file is opened again: a document removed, or removed and indexed
 * again, must not keep its old entries, and a document whose entries were interleaved with those
 * of other documents must be answered once per word.
 */
public class IndexEntriesTest extends TestCase {

	private static final char[] TYPE = "typeDecl".toCharArray();
	private static final char[] METHOD = "methodDecl".toCharArray();
	private static final int EXACT = SearchPattern.R_EXACT_MATCH | SearchPattern.R_CASE_SENSITIVE;

	private File file;
	private Index index;

	public static Test suite() {
		return new TestSuite(IndexEntriesTest.class);
	}

	public IndexEntriesTest(String name) {
		super(name);
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		this.file = File.createTempFile("entries", ".index");
		this.file.delete(); // let the index create it
		this.index = new Index(new FileIndexLocation(this.file), this.file.getPath(), false);
	}

	@Override
	protected void tearDown() throws Exception {
		this.file.delete();
		super.tearDown();
	}

	public void testDocumentIndexedAgain() throws IOException {
		add(TYPE, "Old", "A.java");
		add(TYPE, "Kept", "A.java");
		this.index.remove("A.java");
		add(TYPE, "Kept", "A.java");
		add(TYPE, "New", "A.java");

		assertEntries(
			"documents: A.java\n" +
			"typeDecl Kept: A.java\n" +
			"typeDecl New: A.java",
			"Old", "Kept", "New");
	}

	public void testDocumentIndexedAgainAfterSave() throws IOException {
		add(TYPE, "Old", "A.java");
		add(TYPE, "Kept", "A.java");
		add(TYPE, "Kept", "B.java");
		this.index.save();
		this.index.remove("A.java");
		add(TYPE, "Kept", "A.java");
		add(TYPE, "New", "A.java");
		add(TYPE, "Old", "C.java");

		assertEntries(
			"documents: A.java, B.java, C.java\n" +
			"typeDecl Kept: A.java, B.java\n" +
			"typeDecl New: A.java\n" +
			"typeDecl Old: C.java",
			"Old", "Kept", "New");
	}

	public void testDocumentIndexedAgainManyTimes() throws IOException {
		// no save in between: the entries of each earlier version stay in memory until the index is merged
		for (int i = 0; i < 100; i++) {
			this.index.remove("A.java");
			add(TYPE, "Kept", "A.java");
			add(TYPE, "V" + i, "A.java");
		}
		assertTrue("not saved yet", this.index.hasChanged());

		this.index.monitor.enterRead(); // as a search does: a query only merges the index under its read lock
		try {
			assertEquals("typeDecl Kept: A.java", entries(TYPE, "Kept", EXACT));
		} finally {
			this.index.monitor.exitRead();
		}
		assertFalse("merged by the query", this.index.hasChanged());
		assertEntries(
			"documents: A.java\n" +
			"typeDecl Kept: A.java\n" +
			"typeDecl V99: A.java",
			"Kept", "V0", "V98", "V99");
	}

	public void testRemovedDocument() throws IOException {
		add(TYPE, "Shared", "A.java");
		add(TYPE, "Alone", "A.java");
		add(TYPE, "Shared", "B.java");
		this.index.remove("A.java");

		assertEntries(
			"documents: B.java\n" +
			"typeDecl Shared: B.java",
			"Shared", "Alone");
	}

	public void testRemovedDocumentAfterSave() throws IOException {
		add(TYPE, "Shared", "A.java");
		add(TYPE, "Alone", "A.java");
		add(TYPE, "Shared", "B.java");
		this.index.save();
		this.index.remove("A.java");

		assertEntries(
			"documents: B.java\n" +
			"typeDecl Shared: B.java",
			"Shared", "Alone");
	}

	public void testInterleavedEntries() throws IOException {
		add(TYPE, "Foo", "A.java");
		add(TYPE, "Foo", "B.java");
		add(TYPE, "Foo", "A.java");
		add(TYPE, "Bar", "A.java");
		add(TYPE, "Bar", "B.java");
		add(TYPE, "Bar", "A.java");
		add(TYPE, "Bar", "C.java");

		assertEntries(
			"documents: A.java, B.java, C.java\n" +
			"typeDecl Bar: A.java, B.java, C.java\n" +
			"typeDecl Foo: A.java, B.java",
			"Foo", "Bar");
	}

	public void testSameWordInTwoCategories() throws IOException {
		add(TYPE, "run", "A.java");
		add(METHOD, "run", "B.java");
		add(METHOD, "run", "A.java");

		assertEntries(
			"documents: A.java, B.java\n" +
			"methodDecl run: A.java, B.java\n" +
			"typeDecl run: A.java",
			"run");
	}

	public void testManyWords() throws IOException {
		// enough words for the table of a category to grow several times
		int documents = 10, wordsPerDocument = 30;
		String[] words = new String[documents * wordsPerDocument];
		List<String> entries = new ArrayList<>();
		for (int d = 0; d < documents; d++) {
			String document = "D" + d + ".java", next = "D" + (d + 1) % documents + ".java";
			for (int w = 0; w < wordsPerDocument; w++) {
				String word = words[d * wordsPerDocument + w] = "W" + (d * wordsPerDocument + w);
				add(TYPE, word, document);
				add(TYPE, word, next); // each word is in a document and the next one
				entries.add("typeDecl " + word + ": " + (d + 1 < documents ? document + ", " + next : next + ", " + document));
			}
		}
		entries.sort(null);

		assertEntries(
			"documents: D0.java, D1.java, D2.java, D3.java, D4.java, D5.java, D6.java, D7.java, D8.java, D9.java\n" +
			String.join("\n", entries),
			words);
	}

	private void add(char[] category, String word, String document) {
		this.index.addIndexEntry(category, word.toCharArray(), document);
	}

	/**
	 * Asserts the documents and the entries of each category that the index answers with, in
	 * memory, once saved and once its file is opened again, and that looking up each of the
	 * given words exactly answers with its line of the expected entries, or with nothing.
	 */
	private void assertEntries(String expected, String... words) throws IOException {
		assertAnswers("in memory", expected, words);
		this.index.save();
		assertAnswers("saved", expected, words);
		this.index = new Index(new FileIndexLocation(this.file), this.file.getPath(), true);
		assertAnswers("reopened", expected, words);
	}

	private void assertAnswers(String stage, String expected, String... words) throws IOException {
		String[] documents = this.index.queryDocumentNames(null);
		Arrays.sort(documents);
		String all = "documents: " + String.join(", ", documents);
		for (char[] category : new char[][] { METHOD, TYPE }) {
			String entries = entries(category, null, EXACT);
			if (!entries.isEmpty())
				all += '\n' + entries;
		}
		assertEquals(stage, expected, all);

		for (String word : words) {
			for (char[] category : new char[][] { METHOD, TYPE }) {
				String prefix = new String(category) + ' ' + word + ':';
				String line = Arrays.stream(expected.split("\n")).filter(l -> l.startsWith(prefix)).findFirst().orElse("");
				assertEquals(stage + ", " + prefix, line, entries(category, word, EXACT));
			}
		}
	}

	/** The entries that the index answers with, one line per word: its category, the word and its documents. */
	private String entries(char[] category, String key, int matchRule) throws IOException {
		this.index.startQuery();
		try {
			EntryResult[] results = this.index.query(new char[][] { category }, key == null ? null : key.toCharArray(), matchRule);
			if (results == null)
				return "";
			String[] lines = new String[results.length];
			for (int i = 0; i < results.length; i++) {
				String[] names = results[i].getDocumentNames(this.index);
				Arrays.sort(names);
				lines[i] = new String(category) + ' ' + new String(results[i].getWord()) + ": " + String.join(", ", names);
			}
			Arrays.sort(lines);
			return String.join("\n", lines);
		} finally {
			this.index.stopQuery();
		}
	}
}
