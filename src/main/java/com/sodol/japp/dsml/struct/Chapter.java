package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.StructuralBlock;

public class Chapter extends StructuralBlock {

    protected ChapterTitle chapterTitle;

    public Chapter(StructuralBlock parent) {
        super(parent);
        chapterTitle = new ChapterTitle(this);
        chapterTitle.setText("Chapter title");
        new ChapterOwnContent(this);
    }
}
