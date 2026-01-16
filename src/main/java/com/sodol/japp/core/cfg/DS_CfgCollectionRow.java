package com.sodol.japp.core.cfg;

/**
 * Marker interface for row classes in a DS_MultiRowCollection.
 * Row structure is defined by protected fields.
 *
 * <p>Row classes define the table schema — their protected fields become columns.
 * The collection class (DS_MultiRowCollection) holds the list and controls key construction.
 *
 * @see DS_MultiRowCollection Collection class that holds rows
 */
public interface DS_CfgCollectionRow extends DS_Cfg {
}
