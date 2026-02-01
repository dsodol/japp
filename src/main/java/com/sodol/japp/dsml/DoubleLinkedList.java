package com.sodol.japp.dsml;

// T, U are the same and both implement DoubleLinkedListItem
// in general, you cannot rely on last.next being null, same as first.prev being null:
// this list can be part of another list

public class DoubleLinkedList<T, U extends DoubleLinkedListItem<T>> {
    protected T first;
    protected T last;

    public void insertBefore(DoubleLinkedListItem<T> before, DoubleLinkedListItem<T> item) {
        if (before == first) {
            first = (T) item;
        }
        T oldPrev = before.getPrev();
        before.setPrev((T) item);
        if (oldPrev != null) {
            ((U) oldPrev).setNext((T) item);
        }
        item.setPrev(oldPrev);
        item.setNext((T) before);
    }

    public void append(DoubleLinkedListItem<T> item) {
        if (last == null) {
            first = (T) item;
            last = (T) item;
            return;
        }
        ((U) last).setNext((T) item);
        item.setPrev(last);
        last = (T) item;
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
            return ((U) item).getNext();
        }
    }
}
