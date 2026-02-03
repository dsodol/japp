package com.sodol.japp.dsml;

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

    public void setFirst(T newFirst) {
        this.first = newFirst;
    }

    public void setLast(T newLast) {
        this.last = newLast;
    }

    public T getNext(T item) {
        if (item == last) {
            return null;
        } else {
            return item.getNext();
        }
    }
}
