package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.StructuralBlock;

public class Chapters extends StructuralBlock {
    public Chapters(StructuralBlock parent) {
        super(parent);
        new Chapter(this);
    }

    public Chapters(StructuralBlock parent, String id) {
        super(parent, id);
        // Children come from parsing
    }
}
