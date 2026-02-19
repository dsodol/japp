package com.sodol.japp.dsml.core;

// in general, you cannot rely on last.next being null, same as first.prev being null:
// this list can be part of another list

public class DoubleLinkedList<T extends DoubleLinkedListItem<T>> {
    protected T first;
    protected T last;

    public void insertBefore(T before, T item) {
        if (before == first) {
            first = item;
        }
        T oldPrev = before.getPrev();
        before.setPrev(item);
        if (oldPrev != null) {
            oldPrev.setNext(item);
        }
        item.setPrev(oldPrev);
        item.setNext(before);
    }

    public void insertAfter(T after, T item) {
        if (after == last) {
            last = item;
        }
        T oldNext = after.getNext();
        after.setNext(item);
        if (oldNext != null) {
            oldNext.setPrev(item);
        }
        item.setNext(oldNext);
        item.setPrev(after);
    }

    public void append(T item) {
        if (last == null) {
            first = item;
            last = item;
            return;
        }
        last.setNext(item);
        item.setPrev(last);
        item.setNext(null);
        last = item;
    }

    public T getFirst() {
        return first;
    }

    public T getLast() {
        return last;
    }

    public void setFirst(T newFirst) {
        this.first = newFirst;
    }

    public void setLast(T newLast) {
        this.last = newLast;
    }

    // returns the item which was next and now replaces the deleted item in the list
    public T remove(T item) {
        T prev = item.getPrev();
        T next = item.getNext();
        if (item == first && item == last) {
            first = null;
            last = null;
        } else if (item == first) {
            first = next;
        } else if (item == last) {
            last = prev;
        }
        if (prev != null) prev.setNext(next);
        if (next != null) next.setPrev(prev);

        return next;
    }

    public T getNext(T item) {
        if (item == last) {
            return null;
        } else {
            return item.getNext();
        }
    }

    public int getSize() {
        int count = 0;
        T current = first;
        while (current != null) {
            count++;
            if (current == last) break;
            current = current.getNext();
        }
        return count;
    }
}
