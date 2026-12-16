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
 * while the thread that gives them to this queue puts their entries into the index, in the order it gave them.
 * <p>
 * The index is written by that thread only, and receives the same entries in the same order as when the class
 * files are indexed one after another, so it does not depend on the number of threads that parse them.
 * </p>
 * <p>
 * A queue is used by one thread, which gives it the class files, then calls {@link #finish()}, and always
 * {@link #close()}.
 * </p>
 */
public final class ClassFileIndexingQueue implements AutoCloseable {

	/**
	 * The number of threads that parse class files for the indexing thread, 0 to parse them in the indexing thread.
	 * By default 2, or the number of processors minus one if smaller. Set with the system property
	 * {@value #THREADS_PROPERTY}, which is read once.
	 */
	public static final String THREADS_PROPERTY = "jdt.core.indexManager.classFileThreads"; //$NON-NLS-1$
	public static final int THREADS = Math.max(0,
			Integer.getInteger(THREADS_PROPERTY, Math.min(2, Runtime.getRuntime().availableProcessors() - 1)));

	/** Class files parsed ahead of the one whose entries go into the index next, for each thread. */
	private static final int READ_AHEAD = 16;

	private static final Executor EXECUTOR = THREADS == 0 ? Runnable::run : createPool(THREADS);

	private static Executor createPool(int threads) {
		ThreadPoolExecutor pool = new ThreadPoolExecutor(threads, threads, 1, TimeUnit.MINUTES, new LinkedBlockingQueue<>(),
				Thread.ofPlatform().name("Java indexing class files ", 1).daemon().factory()); //$NON-NLS-1$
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

	private final SearchParticipant participant;
	private final Index index;
	private final IPath indexPath;
	private final Executor executor;
	private final int readAhead;
	private final ArrayDeque<CompletableFuture<ClassFileEntries>> pending = new ArrayDeque<>();

	/**
	 * Returns a queue that gives the class files to the threads that the libraries share, or that indexes them
	 * in the calling thread if {@link #THREADS} is 0.
	 */
	public static ClassFileIndexingQueue forLibrary(SearchParticipant participant, Index index) {
		IPath indexPath = index.getIndexLocation().getIndexPath();
		return new ClassFileIndexingQueue(participant, index, indexPath, EXECUTOR, THREADS * READ_AHEAD);
	}

	/**
	 * @param participant indexes the class files: with an executor of several threads, its
	 *            {@link SearchParticipant#indexDocument} is called by several threads at once, each with its own
	 *            document, and must add the index entries through that document only
	 * @param executor parses the class files
	 * @param readAhead number of class files given to the executor whose entries are not in the index yet,
	 *            beyond which {@link #add(String, byte[])} waits for the oldest one
	 */
	public ClassFileIndexingQueue(SearchParticipant participant, Index index, IPath indexPath, Executor executor, int readAhead) {
		this.participant = participant;
		this.index = index;
		this.indexPath = indexPath;
		this.executor = executor;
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
		this.pending.add(CompletableFuture.supplyAsync(() -> parse(document, indexingThread), this.executor));
		while (isOldestParsed() || this.pending.size() > this.readAhead) {
			addOldest();
		}
	}

	private ClassFileEntries parse(ClassFileEntries document, Thread indexingThread) {
		// a search that waits for the index raises the priority of the indexing thread
		Thread.currentThread().setPriority(indexingThread.getPriority());
		this.participant.indexDocument(document, this.indexPath);
		return document;
	}

	private boolean isOldestParsed() {
		return !this.pending.isEmpty() && this.pending.peek().isDone();
	}

	/**
	 * Waits for the class files given to {@link #add(String, byte[])}, and puts their entries into the index.
	 */
	public void finish() {
		while (!this.pending.isEmpty()) {
			addOldest();
		}
	}

	private void addOldest() {
		ClassFileEntries document = waitFor(this.pending.peek());
		this.pending.poll();
		document.addTo(this.index);
	}

	private static ClassFileEntries waitFor(CompletableFuture<ClassFileEntries> task) {
		try {
			// as in ReadWriteMonitor and JobManager, an interrupt does not stop the indexing thread: join() keeps
			// waiting, and leaves the thread interrupted
			return task.join();
		} catch (CompletionException e) {
			if (e.getCause() instanceof RuntimeException runtimeException)
				throw runtimeException;
			if (e.getCause() instanceof Error error)
				throw error;
			throw e;
		}
	}

	/**
	 * Forgets the class files whose entries are not in the index yet.
	 */
	@Override
	public void close() {
		for (CompletableFuture<ClassFileEntries> task : this.pending) {
			task.cancel(false);
		}
		this.pending.clear();
	}
}
