# Guide Additions

This document captures additions and clarifications to the main guides discovered during development.

## 1. Frame settings (configuration) persistence
If a frame has settings it needs to persist, it SHOULD NOT have a separate Cfg class.
It should implement DS_SingleRowCfg.

MyFrame implements DS_SingleRowCfg {
    @DS_ORM Integer mySettingCfg;
}

## 2. SWT fixes

Note we compile SWT from source (which is in the project). 

1. register exe's icon instead of generic app icon

## 3. Default subapp

Note: DefaultSubapp ALWAYS EXISTS AND ALWAYS ENABLED. 

It is initialized before all other subapps;
subapps can refer to the frames from default subapp (e.g. FileBrowser2).