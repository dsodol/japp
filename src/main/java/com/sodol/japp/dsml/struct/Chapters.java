package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.StructuralBlock;

public class Chapters extends StructuralBlock {
    public Chapters(StructuralBlock parent) {
        super(parent);
        new Chapter(this);
    }
}
