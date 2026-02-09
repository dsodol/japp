package com.sodol.japp.dsml.core;

public interface DoubleLinkedListItem<T> {

    T getNext();

    T getPrev();

    void setPrev(T prev);

    void setNext(T next);

}
