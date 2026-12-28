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
package org.eclipse.jdt.internal.core.search.indexing;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.eclipse.core.runtime.IPath;
import org.eclipse.jdt.core.search.SearchParticipant;
import org.eclipse.jdt.internal.core.index.Index;
import org.eclipse.jdt.internal.core.search.JavaSearchDocument;

/**
 * Indexes the class files of a library: an executor parses the class files and keeps their index entries,
 * and another one puts these entries into the index, while the thread that uses this queue reads the next class files.
 * <p>
 * The entries of a class file go into the index once those of the class file before are there: the index has one
 * writer at a time, and receives the same entries in the same order as when the class files are indexed one after
 * another. So it does not depend on the threads.
 * </p>
 * <p>
 * The thread that uses this queue must not use the index between the first {@link #add(String, byte[])} and the end of
 * {@link #finish()} or {@link #close()}. After that, no other thread writes the index.
 * </p>
 * <p>
 * A queue is used by one thread, which gives it the class files, then calls {@link #finish()}, and always
 * {@link #close()}.
 * </p>
 */
public final class ClassFileIndexingQueue implements AutoCloseable {

	/**
	 * The number of threads that parse class files for the indexing thread, beside the one that puts their entries into
	 * the index. With 0, the indexing thread does everything.
	 * By default 2, or the number of processors minus one if smaller. Set with the system property
	 * {@value #THREADS_PROPERTY}, which is read once.
	 */
	public static final String THREADS_PROPERTY = "jdt.core.indexManager.classFileThreads"; //$NON-NLS-1$
	public static final int THREADS = Math.max(0,
			Integer.getInteger(THREADS_PROPERTY, Math.min(2, Runtime.getRuntime().availableProcessors() - 1)));

	/** Class files parsed ahead of the one whose entries go into the index next, for each thread. */
	private static final int READ_AHEAD = 16;

	private static final Executor PARSER = THREADS == 0 ? Runnable::run : createPool(THREADS, "Java indexing class files "); //$NON-NLS-1$
	private static final Executor WRITER = THREADS == 0 ? Runnable::run : createPool(1, "Java indexing entries "); //$NON-NLS-1$

	private static Executor createPool(int threads, String threadName) {
		ThreadPoolExecutor pool = new ThreadPoolExecutor(threads, threads, 1, TimeUnit.MINUTES, new LinkedBlockingQueue<>(),
				Thread.ofPlatform().name(threadName, 1).daemon().factory());
		pool.allowCoreThreadTimeOut(true);
		return pool;
	}

	/**
	 * A class file whose index entries are kept until they go into the index.
	 */
	private static final class ClassFileEntries extends JavaSearchDocument {
		private record Entry(char[] category, char[] key) {}

		private final List<Entry> entries = new ArrayList<>();

		ClassFileEntries(String documentPath, byte[] contents, SearchParticipant participant) {
			super(documentPath, contents, participant);
		}

		@Override
		public void addIndexEntry(char[] category, char[] key) {
			this.entries.add(new Entry(category, key));
		}

		@Override
		public void removeAllIndexEntries() {
			this.entries.clear();
		}

		void addTo(Index index) {
			String documentName = index.containerRelativePath(getPath());
			index.remove(documentName); // in case the document was already indexed
			for (Entry entry : this.entries) {
				index.addIndexEntry(entry.category(), entry.key(), documentName);
			}
		}
	}

	/** A class file given to {@link #add(String, byte[])}: its parsing, then the addition of its entries to the index. */
	private record PendingClassFile(CompletableFuture<ClassFileEntries> parsed, CompletableFuture<Void> added) {}

	private final SearchParticipant participant;
	private final Index index;
	private final IPath indexPath;
	private final Executor parser;
	private final Executor writer;
	private final int readAhead;
	private final ArrayDeque<PendingClassFile> pending = new ArrayDeque<>();
	private CompletableFuture<Void> lastAdded = CompletableFuture.completedFuture(null);

	/**
	 * Returns a queue that uses the threads that the libraries share, or that indexes the class files
	 * in the calling thread if {@link #THREADS} is 0.
	 */
	public static ClassFileIndexingQueue forLibrary(SearchParticipant participant, Index index) {
		IPath indexPath = index.getIndexLocation().getIndexPath();
		return new ClassFileIndexingQueue(participant, index, indexPath, PARSER, WRITER, THREADS * READ_AHEAD);
	}

	/**
	 * @param participant indexes the class files: with an executor of several threads, its
	 *            {@link SearchParticipant#indexDocument} is called by several threads at once, each with its own
	 *            document, and must add the index entries through that document only
	 * @param parser parses the class files
	 * @param writer puts the entries into the index, for one class file at a time
	 * @param readAhead number of class files given to the parser whose entries are not in the index yet,
	 *            beyond which {@link #add(String, byte[])} waits for the oldest one
	 */
	public ClassFileIndexingQueue(SearchParticipant participant, Index index, IPath indexPath, Executor parser, Executor writer,
			int readAhead) {
		this.participant = participant;
		this.index = index;
		this.indexPath = indexPath;
		this.parser = parser;
		this.writer = writer;
		this.readAhead = readAhead;
	}

	/**
	 * Indexes a class file of the library: its entries are in the index when {@link #finish()} returns.
	 *
	 * @param documentPath path of the class file, which the index makes relative to the library
	 * @param contents bytes of the class file
	 */
	public void add(String documentPath, byte[] contents) {
		ClassFileEntries document = new ClassFileEntries(documentPath, contents, this.participant);
		Thread indexingThread = Thread.currentThread();
		CompletableFuture<ClassFileEntries> parsed = CompletableFuture.supplyAsync(() -> parse(document, indexingThread), this.parser);
		this.lastAdded = this.lastAdded.thenAcceptBothAsync(parsed, (_, entries) -> addToIndex(entries, indexingThread), this.writer);
		this.pending.add(new PendingClassFile(parsed, this.lastAdded));
		while (isOldestAdded() || this.pending.size() > this.readAhead) {
			waitForOldest();
		}
	}

	private ClassFileEntries parse(ClassFileEntries document, Thread indexingThread) {
		takePriorityOf(indexingThread);
		this.participant.indexDocument(document, this.indexPath);
		return document;
	}

	private void addToIndex(ClassFileEntries entries, Thread indexingThread) {
		takePriorityOf(indexingThread);
		entries.addTo(this.index);
	}

	/** A search that waits for the index raises the priority of the indexing thread. */
	private static void takePriorityOf(Thread indexingThread) {
		Thread.currentThread().setPriority(indexingThread.getPriority());
	}

	private boolean isOldestAdded() {
		return !this.pending.isEmpty() && this.pending.peek().added().isDone();
	}

	/**
	 * Waits until the entries of the class files given to {@link #add(String, byte[])} are in the index.
	 */
	public void finish() {
		while (!this.pending.isEmpty()) {
			waitForOldest();
		}
	}

	private void waitForOldest() {
		waitFor(this.pending.peek().added());
		this.pending.poll();
	}

	private static void waitFor(CompletableFuture<Void> added) {
		try {
			// as in ReadWriteMonitor and JobManager, an interrupt does not stop the indexing thread: join() keeps
			// waiting, and leaves the thread interrupted
			added.join();
		} catch (CompletionException e) {
			if (e.getCause() instanceof RuntimeException runtimeException)
				throw runtimeException;
			if (e.getCause() instanceof Error error)
				throw error;
			throw e;
		}
	}

	/**
	 * Forgets the class files that are not parsed yet, and waits until no other thread writes the index.
	 */
	@Override
	public void close() {
		for (PendingClassFile classFile : this.pending) {
			classFile.parsed().cancel(false);
		}
		this.pending.clear();
		this.lastAdded.handle((_, _) -> null).join();
	}
}
