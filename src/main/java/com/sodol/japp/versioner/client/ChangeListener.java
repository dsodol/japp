package com.sodol.japp.versioner.client;

import com.sodol.japp.versioner.shared.ChangeType;

import java.util.Set;

/**
 * Listener for server-side data changes received via long-poll.
 */
public interface ChangeListener {

    /**
     * Called when changes are detected on the server.
     * @param changedTypes the types of data that changed
     */
    void onChanged(Set<ChangeType> changedTypes);
}
