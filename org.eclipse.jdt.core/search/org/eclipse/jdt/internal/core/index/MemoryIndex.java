/*******************************************************************************
 * Copyright (c) 2000, 2026 IBM Corporation and others.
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
 *******************************************************************************/
package org.eclipse.jdt.internal.core.index;

import java.util.Arrays;
import org.eclipse.jdt.core.compiler.CharOperation;
import org.eclipse.jdt.core.search.SearchPattern;
import org.eclipse.jdt.internal.compiler.util.HashtableOfObject;
import org.eclipse.jdt.internal.compiler.util.SimpleLookupTable;
import org.eclipse.jdt.internal.compiler.util.SimpleSet;

/**
 * The entries indexed since the index was last saved, kept the way they are saved and queried: for
 * each category, each word with the numbers of the documents it was indexed for.
 */
public class MemoryIndex {

public int NUM_CHANGES = 100; // number of separate document changes... used to decide when to merge

/**
 * The documents added, changed or removed since the index was last saved: the name of each maps to
 * its document number, or to null for a document which was removed.
 */
SimpleLookupTable docsToReferences;
/**
 * The name of each document number, or null once the document is removed: the entries of that number no
 * longer count. A document removed and then indexed again gets a new number.
 */
private String[] documentNames;
private int documentCount;
/** Whether the entries of a document may have come after the entries of another one, so that a word may list a document twice */
private boolean entriesInterleaved;
HashtableOfObject categories; // category name -> CategoryWords

private String lastDocumentName;
private int lastDocumentNumber;
private char[] lastCategory;
private CategoryWords lastCategoryWords;

/**
 * The words of a category, each with the numbers of the documents it was indexed for. Each slot keeps the
 * hash code of its word, so that a probe only reads the words whose hash code is equal.
 */
static final class CategoryWords {
	// the word of each slot, or null for an empty slot
	char[][] words;
	// hashCode(words[i]) | Integer.MIN_VALUE, or 0 for an empty slot
	private int[] hashes;
	// for each word, the number of its documents followed by their numbers, in the order they were indexed
	int[][] documents;
	int elementSize;
	private int threshold;

	CategoryWords() {
		init(16);
	}

	private void init(int capacity) {
		this.words = new char[capacity][];
		this.hashes = new int[capacity];
		this.documents = new int[capacity][];
		this.threshold = capacity * 2 / 3; // always leaves an empty slot, so a probe ends
	}

	private static int storedHash(char[] word) {
		return CharOperation.hashCode(word) | Integer.MIN_VALUE; // never 0, the mark of an empty slot
	}

	private static int slot(int storedHash, int mask) {
		return (storedHash ^ (storedHash >>> 16)) & mask;
	}

	private static int next(int slot, int mask) {
		return (slot + 1) & mask;
	}

	private int indexOf(char[] word, int storedHash) {
		int[] table = this.hashes;
		int mask = table.length - 1;
		int index = slot(storedHash, mask);
		int current;
		while ((current = table[index]) != 0) {
			if (current == storedHash && CharOperation.equals(this.words[index], word))
				return index;
			index = next(index, mask);
		}
		return -1 - index; // the empty slot ending the probe
	}

	void add(char[] word, int documentNumber) {
		int storedHash = storedHash(word);
		int index = indexOf(word, storedHash);
		if (index >= 0) {
			int[] numbers = this.documents[index];
			int count = numbers[0];
			if (numbers[count] == documentNumber)
				return; // the entries of a document come one after another: already listed
			if (count + 1 == numbers.length)
				System.arraycopy(numbers, 0, numbers = this.documents[index] = new int[numbers.length * 2], 0, count + 1);
			numbers[++count] = documentNumber;
			numbers[0] = count;
			return;
		}
		index = -1 - index;
		this.hashes[index] = storedHash;
		this.words[index] = word;
		this.documents[index] = new int[] {1, documentNumber};
		if (++this.elementSize > this.threshold)
			rehash();
	}

	/** @return the number of documents followed by their numbers, or null if the word is not in the category */
	int[] documentsOf(char[] word) {
		int index = indexOf(word, storedHash(word));
		return index >= 0 ? this.documents[index] : null;
	}

	private void rehash() {
		char[][] oldWords = this.words;
		int[] oldHashes = this.hashes;
		int[][] oldDocuments = this.documents;
		init(oldHashes.length * 2);
		int[] newHashes = this.hashes;
		int mask = newHashes.length - 1;
		for (int i = 0, l = oldHashes.length; i < l; i++) {
			int storedHash = oldHashes[i];
			if (storedHash != 0) {
				int index = slot(storedHash, mask);
				while (newHashes[index] != 0)
					index = next(index, mask);
				newHashes[index] = storedHash;
				this.words[index] = oldWords[i];
				this.documents[index] = oldDocuments[i];
			}
		}
	}
}

MemoryIndex() {
	this.docsToReferences = new SimpleLookupTable(7);
	this.documentNames = new String[16];
	this.categories = new HashtableOfObject();
}
void addDocumentNames(String substring, SimpleSet results) {
	// assumed the disk index already skipped over documents which have been added/changed/deleted
	Object[] paths = this.docsToReferences.keyTable;
	Object[] numbers = this.docsToReferences.valueTable;
	if (substring == null) { // add all new/changed documents
		for (int i = 0, l = numbers.length; i < l; i++)
			if (numbers[i] != null)
				results.add(paths[i]);
	} else {
		for (int i = 0, l = numbers.length; i < l; i++)
			if (numbers[i] != null && ((String) paths[i]).startsWith(substring, 0))
				results.add(paths[i]);
	}
}
void addIndexEntry(char[] category, char[] key, String documentName) {
	int documentNumber;
	if (documentName.equals(this.lastDocumentName)) {
		documentNumber = this.lastDocumentNumber;
	} else {
		// assumed a document was removed before its reindexed
		Integer number = (Integer) this.docsToReferences.get(documentName);
		if (number == null) {
			documentNumber = this.documentCount++;
			if (documentNumber == this.documentNames.length)
				System.arraycopy(this.documentNames, 0, this.documentNames = new String[documentNumber * 2], 0, documentNumber);
			this.documentNames[documentNumber] = documentName;
			this.docsToReferences.put(documentName, Integer.valueOf(documentNumber));
		} else {
			documentNumber = number.intValue();
			this.entriesInterleaved = true; // back to a document after the entries of another one
		}
		this.lastDocumentName = documentName;
		this.lastDocumentNumber = documentNumber;
	}

	CategoryWords words;
	if (category == this.lastCategory) {
		words = this.lastCategoryWords;
	} else {
		words = (CategoryWords) this.categories.get(category);
		if (words == null)
			this.categories.put(category, words = new CategoryWords());
		this.lastCategory = category;
		this.lastCategoryWords = words;
	}
	words.add(key, documentNumber);
}
HashtableOfObject addQueryResults(char[][] categoryNames, char[] key, int matchRule, HashtableOfObject results) {
	// assumed the disk index already skipped over documents which have been added/changed/deleted
	// results maps a word -> EntryResult
	boolean exactKey = matchRule == (SearchPattern.R_EXACT_MATCH | SearchPattern.R_CASE_SENSITIVE) && key != null;
	for (char[] category : categoryNames) {
		CategoryWords words = (CategoryWords) this.categories.get(category);
		if (words == null)
			continue;
		if (exactKey) {
			int[] numbers = words.documentsOf(key);
			if (numbers != null)
				results = addQueryResult(results, key, numbers);
		} else {
			char[][] table = words.words;
			int[][] documents = words.documents;
			for (int i = 0, l = table.length; i < l; i++) {
				char[] word = table[i];
				if (word != null && Index.isMatch(key, word, matchRule))
					results = addQueryResult(results, word, documents[i]);
			}
		}
	}
	return results;
}
/** Adds the names of the documents of the word to its result, unless all of them were removed since. */
private HashtableOfObject addQueryResult(HashtableOfObject results, char[] word, int[] numbers) {
	String[] names = this.documentNames;
	int count = numbers[0];
	int i = 1;
	while (i <= count && names[numbers[i]] == null)
		i++; // a document removed since
	if (i > count)
		return results; // all of them were

	if (results == null)
		results = new HashtableOfObject();
	EntryResult result = (EntryResult) results.get(word);
	if (result == null)
		results.put(word, result = new EntryResult(word, null));
	for (; i <= count; i++) {
		String name = names[numbers[i]];
		if (name != null)
			result.addDocumentName(name);
	}
	return results;
}
/**
 * @param positionOfName the position in the saved index of each document of this index that was not removed
 * @return the position in the saved index of each document number, or -1 for a document removed since
 */
int[] positionOfNumbers(SimpleLookupTable positionOfName) {
	int[] positions = new int[this.documentCount];
	for (int i = 0, l = positions.length; i < l; i++) {
		String name = this.documentNames[i];
		positions[i] = name == null ? -1 : ((Integer) positionOfName.get(name)).intValue();
	}
	return positions;
}
/**
 * @param numbers the number of documents of a word followed by their numbers
 * @param positionOfNumber the position in the saved index of each document number, from {@link #positionOfNumbers}
 * @return the positions of the documents of the word, each once, or null if all of them were removed since
 */
int[] positionsOf(int[] numbers, int[] positionOfNumber) {
	int count = numbers[0];
	int[] positions = new int[count];
	int size = 0;
	for (int i = 1; i <= count; i++) {
		int position = positionOfNumber[numbers[i]];
		if (position >= 0)
			positions[size++] = position;
	}
	if (size == 0)
		return null;
	if (this.entriesInterleaved && size > 1) {
		Arrays.sort(positions, 0, size);
		int unique = 1;
		for (int i = 1; i < size; i++)
			if (positions[i] != positions[unique - 1])
				positions[unique++] = positions[i];
		size = unique;
	}
	if (size < count)
		System.arraycopy(positions, 0, positions = new int[size], 0, size);
	return positions;
}
boolean hasChanged() {
	return this.docsToReferences.elementSize > 0;
}
void remove(String documentName) {
	if (documentName.equals(this.lastDocumentName)) {
		this.lastDocumentName = null;
	}
	Integer number = (Integer) this.docsToReferences.get(documentName);
	if (number != null)
		this.documentNames[number.intValue()] = null; // its entries no longer count
	this.docsToReferences.put(documentName, null);
}
boolean shouldMerge() {
	// a document indexed again counts each time, since its old entries are kept until the index is merged
	return Math.max(this.docsToReferences.elementSize, this.documentCount) >= this.NUM_CHANGES;
}
}
