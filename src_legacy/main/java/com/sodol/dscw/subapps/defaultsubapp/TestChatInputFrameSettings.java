package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for TestChatInputFrame.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code chatWeight}, {@code inputWeight} — sash weights in percent</li>
 * </ul>
 */
public class TestChatInputFrameSettings implements DS_SingleRowSettings {

    @DS_ORM protected int chatWeight = 70;
    @DS_ORM protected int inputWeight = 30;

    public int getChatWeight() { return chatWeight; }
    public void setChatWeight(int chatWeight) { this.chatWeight = chatWeight; }

    public int getInputWeight() { return inputWeight; }
    public void setInputWeight(int inputWeight) { this.inputWeight = inputWeight; }
}
