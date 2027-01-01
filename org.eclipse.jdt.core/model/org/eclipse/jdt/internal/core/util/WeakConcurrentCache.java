/*******************************************************************************
 * Copyright (c) 2026 Hannes Wellmann and others.
 *
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License 2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Hannes Wellmann - initial API and implementation
 *******************************************************************************/

package org.eclipse.jdt.internal.core.util;

import java.lang.ref.PhantomReference;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class WeakConcurrentCache<T> {

	private static final class WeakElement<T> extends WeakReference<T> {
		private final int hash;

		WeakElement(T object, int hash, ReferenceQueue<T> queue) {
			super(object, queue);
			this.hash = hash;
		}

		@Override
		public int hashCode() {
			// It is essential that the hash value does not change if the referenced object is garbage collected, to be
			// able to remove this element from the map after the referent was gc'ed.
			return this.hash;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other) { // This is essential for the removal case
				return true;
			}
			Object otherObject = getReferent(other);
			if (otherObject == null) {
				return false;
			}
			Object object = get();
			return object != null && object.equals(otherObject);
		}

		@Override
		public String toString() {
			T value = get();
			return value == null ? "[reclaimed]" : value.toString(); //$NON-NLS-1$
		}
	}

	/// A light-weight lookup object that considers itself equal to a [WeakElements](WeakElement) with equal referent.
	/// Instances are only used as a probe to {@link Map#get(Object) get} equivalent [WeakElement] from a [Map].
	private record Lookup(Object object, int hash) {
		@Override
		public int hashCode() {
			return this.hash;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other) {
				return true;
			}
			Object otherObject = getReferent(other);
			return otherObject != null && this.object.equals(otherObject);
		}
	}

	private static Object getReferent(Object other) {
		if (other instanceof WeakElement<?> key) {
			return key.get();
		} else if (other instanceof Lookup key) {
			return key.object();
		} else {
			return null;
		}
	}

	private final ReferenceQueue<T> queue = new ReferenceQueue<>();
	private final Map<WeakElement<T>, WeakElement<T>> entries;

	public WeakConcurrentCache(int expectedSize) {
		this.entries = new ConcurrentHashMap<>(expectedSize * 4 / 3 + 1);
		startReferenceCleaner(this, this.queue, this.entries);
	}

	private static <T> void startReferenceCleaner(Object context, ReferenceQueue<T> queue, Map<?, ?> entries) {
		// Drain the queue of reclaimed entries as long as the map itself is reachable
		// Ensure the cleaner thread does not have a reference to the map!
		PhantomReference<?> thisReference = new PhantomReference<>(context, null);
		Thread.ofVirtual().start(() -> {
			while (!thisReference.refersTo(null)) {
				try {
					Reference<? extends T> element = queue.remove(30_000);
					if (element != null) {
						entries.remove(element, element);
					}
				} catch (InterruptedException e) {
					return;
				}
			}
		});
	}

	/// Returns the equal element contained in this cache that is equal to the given `object` or the `object` itself if
	/// this cache didn't contain an equal element and that `object` was added to this cache.
	///
	/// @param object
	///                   the object for which the cached element is returned
	/// @return the cached element equal or identical to the given object
	///
	public T get(T object) {
		Objects.requireNonNull(object);
		try {
			int hash = object.hashCode();
			Lookup probe = new Lookup(object, hash);
			while (true) {
				@SuppressWarnings("unlikely-arg-type")
				WeakElement<T> element = this.entries.get(probe);
				if (element == null) {
					WeakElement<T> reference = new WeakElement<>(object, hash, this.queue);
					element = this.entries.putIfAbsent(reference, reference);
					if (element == null) {
						return object;
					}
				}
				T value = element.get();
				if (value != null) {
					return value;
				}
				// The referent was collected during the lookup.
				this.entries.remove(element, element);
			}
		} finally {
			Reference.reachabilityFence(object);
		}
	}

	public T getIfPresent(T object) {
		Objects.requireNonNull(object);
		Lookup probe = new Lookup(object, object.hashCode());
		@SuppressWarnings("unlikely-arg-type")
		WeakElement<T> element = this.entries.get(probe);
		if (element != null) {
			return element.get();
		}
		return null;
	}

	@Override
	public String toString() {
		return this.entries.keySet().stream() //
				.map(Reference::get).filter(Objects::nonNull).map(Object::toString) //
				.collect(Collectors.joining(", ", "[", "]")); //$NON-NLS-1$//$NON-NLS-2$//$NON-NLS-3$
	}
}
