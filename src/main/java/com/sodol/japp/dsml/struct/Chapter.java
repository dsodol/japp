package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.core.StructuralBlock;

public class Chapter extends StructuralBlock {

    protected ChapterTitle chapterTitle;

    public Chapter(StructuralBlock parent) {
        super(parent);
        chapterTitle = new ChapterTitle(this);
        chapterTitle.setText("Chapter title");
        new ChapterNumberAuto(chapterTitle);
        new ChapterOwnContent(this);
    }

    public Chapter(StructuralBlock parent, String id) {
        super(parent, id);
        // Children come from parsing
    }
}
