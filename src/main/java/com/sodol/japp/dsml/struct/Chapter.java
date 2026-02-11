package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.core.StructuralBlock;

public class Chapter extends StructuralBlock {

    protected ChapterTitle chapterTitle;

    public Chapter(StructuralBlock parent, String id) {
        super(parent, id);
    }
}
