# Markdown Syntax Reference (Pure Markdown)

This document demonstrates all major markdown syntax elements for testing markdown renderers. No HTML support required.

---

## Table of Contents

1. [Headings](#headings)
2. [Paragraphs and Line Breaks](#paragraphs-and-line-breaks)
3. [Emphasis](#emphasis)
4. [Blockquotes](#blockquotes)
5. [Lists](#lists)
6. [Code](#code)
7. [Horizontal Rules](#horizontal-rules)
8. [Links](#links)
9. [Images](#images)
10. [Tables](#tables)
11. [Fenced Code Blocks](#fenced-code-blocks)
12. [Footnotes](#footnotes)
13. [Heading IDs](#heading-ids)
14. [Definition Lists](#definition-lists)
15. [Strikethrough](#strikethrough)
16. [Task Lists](#task-lists)
17. [Emoji](#emoji)
18. [Highlight](#highlight)
19. [Subscript and Superscript](#subscript-and-superscript)
20. [Automatic URL Linking](#automatic-url-linking)
21. [Escaping Characters](#escaping-characters)

---

## Headings

# Heading Level 1
## Heading Level 2
### Heading Level 3
#### Heading Level 4
##### Heading Level 5
###### Heading Level 6

### Alternate Syntax (Setext)

Heading Level 1
===============

Heading Level 2
---------------

---

## Paragraphs and Line Breaks

This is a paragraph. Paragraphs are separated by blank lines.

This is another paragraph. It demonstrates how markdown handles multiple lines of text.

To create a line break,  
add two spaces at the end of a line,  
and then press return.

---

## Emphasis

*This text is italic* and _this is also italic_.

**This text is bold** and __this is also bold__.

***This text is bold and italic*** and ___this is too___.

You can also do **_this_** or *__this__* for bold and italic.

Love**is**bold - bold in the middle of a word.

A*cat*meow - italic in the middle of a word.

This is really***very***important - bold and italic in the middle.

---

## Blockquotes

> This is a blockquote.
> It can span multiple lines.

### Blockquotes with Multiple Paragraphs

> This is the first paragraph in a blockquote.
>
> This is the second paragraph in the same blockquote.

### Nested Blockquotes

> This is the outer blockquote.
>
> > This is a nested blockquote.
> > It's indented further.
>
> Back to the outer level.

### Blockquotes with Other Elements

> #### Quarterly Results
>
> - Revenue was off the chart.
> - Profits were higher than ever.
>
> *Everything* is going according to **plan**.

---

## Lists

### Ordered Lists

1. First item
2. Second item
3. Third item
4. Fourth item

You can use any numbers:

1. First item
1. Second item
1. Third item
1. Fourth item

### Nested Ordered Lists

1. First item
2. Second item
3. Third item
    1. Indented item
    2. Indented item
4. Fourth item

### Unordered Lists

- First item
- Second item
- Third item
- Fourth item

Using asterisks:

* First item
* Second item
* Third item
* Fourth item

Using plus signs:

+ First item
+ Second item
+ Third item
+ Fourth item

### Nested Unordered Lists

- First item
- Second item
- Third item
    - Indented item
    - Indented item
- Fourth item

### Mixed Lists

1. First ordered item
2. Second ordered item
    - Unordered sub-item
    - Another sub-item
3. Third ordered item

### Lists with Other Elements

#### Paragraphs in Lists

* This is the first list item.
* Here's the second list item.

    I need to add another paragraph below the second list item.

* And here's the third list item.

#### Blockquotes in Lists

* This is the first list item.
* Here's the second list item.

    > A blockquote would look great below the second list item.

* And here's the third list item.

#### Code Blocks in Lists

1. Open the file.
2. Find the following code block on line 21:

        <html>
          <head>
            <title>Test</title>
          </head>
        </html>

3. Update the title to match the name of your website.

### Escaping Numbers in Lists

- 1968\. A great year!
- I think 1969 was second best.

---

## Code

### Inline Code

At the command prompt, type `nano`.

### Escaping Backticks

``Use `code` in your Markdown file.``

### Code Blocks (Indented)

This is a normal paragraph:

    <html>
      <head>
        <title>Test</title>
      </head>
    </html>

---

## Horizontal Rules

You can create a horizontal rule with three or more asterisks:

***

Or with three or more dashes:

---

Or with three or more underscores:

___

---

## Links

### Basic Links

My favorite search engine is [Duck Duck Go](https://duckduckgo.com).

### Links with Titles

My favorite search engine is [Duck Duck Go](https://duckduckgo.com "The best search engine for privacy").

### URLs and Email Addresses

<https://www.markdownguide.org>
<fake@example.com>

### Formatting Links

I love supporting the **[EFF](https://eff.org)**.  
This is the *[Markdown Guide](https://www.markdownguide.org)*.  
See the section on [`code`](#code).

### Reference-style Links

This is [a reference-style link][1].

This is [another reference link][link-reference].

You can also use [implicit link references][] by using the link text itself as the reference.

[1]: https://www.example.com
[link-reference]: https://www.example.com "Optional Title"
[implicit link references]: https://www.example.com

---

## Images

### Basic Image

![Markdown Logo](https://markdown-here.com/img/icon256.png "Markdown Logo")

### Linked Image

[![Markdown Logo](https://markdown-here.com/img/icon256.png "Click me!")](https://www.markdownguide.org)

### Reference-style Images

![Markdown Logo][logo]

[logo]: https://markdown-here.com/img/icon256.png "Markdown Logo"

---

## Tables

### Basic Table

| Syntax      | Description |
| ----------- | ----------- |
| Header      | Title       |
| Paragraph   | Text        |

### Aligned Tables

| Left Aligned | Center Aligned | Right Aligned |
| :---         |     :---:      |          ---: |
| Cell 1       | Cell 2         | Cell 3        |
| Cell 4       | Cell 5         | Cell 6        |

### Table with Formatting

| Command | Description |
| --- | --- |
| `git status` | List all *new or modified* files |
| `git diff` | Show file differences that **haven't been** staged |

### Escaping Pipes in Tables

You can use backslash to escape pipes: \| is a pipe character.

---

## Fenced Code Blocks

### Without Language Specification

```
{
  "firstName": "John",
  "lastName": "Smith",
  "age": 25
}
```

### With Syntax Highlighting

#### JSON

```json
{
  "firstName": "John",
  "lastName": "Smith",
  "age": 25
}
```

#### JavaScript

```javascript
function greet(name) {
  console.log(`Hello, ${name}!`);
}

greet("World");
```

#### Python

```python
def fibonacci(n):
    if n <= 1:
        return n
    return fibonacci(n-1) + fibonacci(n-2)

print(fibonacci(10))
```

#### HTML

```html
<!DOCTYPE html>
<html>
<head>
    <title>Page Title</title>
</head>
<body>
    <h1>This is a Heading</h1>
    <p>This is a paragraph.</p>
</body>
</html>
```

#### CSS

```css
body {
  font-family: Arial, sans-serif;
  margin: 0;
  padding: 20px;
}

h1 {
  color: #333;
  font-size: 2em;
}
```

#### Bash

```bash
#!/bin/bash
echo "Hello, World!"
for i in {1..5}; do
  echo "Number: $i"
done
```

---

## Footnotes

Here's a sentence with a footnote.[^1]

This reference has a longer footnote.[^longnote]

[^1]: This is the first footnote.

[^longnote]: Here's one with multiple paragraphs and code.

    Indent paragraphs to include them in the footnote.

    `{ my code }`

    Add as many paragraphs as you like.

---

## Heading IDs {#custom-heading-id}

### Linking to Heading IDs

You can link to [Heading IDs](#custom-heading-id) using the custom ID.

You can also link to [Tables](#tables) or any other heading.

---

## Definition Lists

First Term
: This is the definition of the first term.

Second Term
: This is one definition of the second term.
: This is another definition of the second term.

API
: Application Programming Interface
: A set of functions and procedures allowing the creation of applications.

---

## Strikethrough

~~The world is flat.~~ We now know that the world is round.

~~This text is crossed out~~ but this text is not.

---

## Task Lists

- [x] Write the press release
- [x] Update the website
- [ ] Contact the media
- [ ] Schedule the launch event
- [x] Prepare marketing materials

### Nested Task Lists

- [x] Complete project setup
    - [x] Initialize repository
    - [x] Install dependencies
    - [ ] Configure CI/CD
- [ ] Develop features
    - [x] Feature A
    - [ ] Feature B
    - [ ] Feature C
- [ ] Testing and deployment

---

## Emoji

### Copy and Paste Method

I love markdown! ❤️ 🎉 🚀

### Shortcode Method (if supported)

Gone camping! :tent: Be back soon.

That is so funny! :joy:

:smile: :heart: :thumbsup: :fire: :rocket:

---

## Highlight

I need to highlight these ==very important words==.

This is normal text, but ==this part is highlighted==.

---

## Subscript and Superscript

### Subscript

H~2~O is the chemical formula for water.

The formula is: C~6~H~12~O~6~

### Superscript

E = mc^2^ is Einstein's famous equation.

2^10^ = 1024

X^2^ + Y^2^ = Z^2^

---

## Automatic URL Linking

http://www.example.com

https://www.github.com

### Disabling Automatic URL Linking

`http://www.example.com`

---

## Escaping Characters

\* Without the backslash, this would be a bullet in an unordered list.

\# This won't be a heading.

\[This won't be a link\]

Special characters that can be escaped:

- \\ backslash
- \` backtick
- \* asterisk
- \_ underscore
- \{ \} curly braces
- \[ \] brackets
- \< \> angle brackets
- \( \) parentheses
- \# hash mark
- \+ plus sign
- \- minus sign
- \. dot
- \! exclamation mark
- \| pipe

---

## Edge Cases and Tricky Combinations

### Multiple Emphasis Markers

This has *italic, **bold inside italic**, and more italic*.

This has **bold, *italic inside bold*, and more bold**.

### Empty Elements

This is a paragraph with an empty link: []().

Empty emphasis: ** ** and __ __.

Empty code: `` ``.

### Nested Lists with Multiple Levels

1. Level 1 item 1
    1. Level 2 item 1
        1. Level 3 item 1
        2. Level 3 item 2
    2. Level 2 item 2
2. Level 1 item 2
    - Mixed list level 2
        - Level 3
            - Level 4

### Links in Headings

## This is a [heading with a link](https://example.com)

### Code in Various Contexts

Inside paragraph: Use the `print()` function.

Inside list:
- The `grep` command
- The `sed` command

Inside blockquote:
> Use `cd` to change directory.

Inside table:

| Command | Usage |
| --- | --- |
| `ls` | List files |
| `cd` | Change directory |

### Special Cases

Text with trailing spaces (for line breaks):  
This should be on a new line.

Text without trailing spaces:
This should continue on the same paragraph.

---

## Complex Example

This section combines multiple markdown features:

> ### Important Notice {#notice}
>
> This is a **critical** announcement with the following action items:
>
> 1. Review the [documentation](https://example.com)
> 2. Update your `config.json` file:
>
>    ```json
>    {
>      "version": "2.0",
>      "enabled": true
>    }
>    ```
>
> 3. Deploy the changes
>
> **Warning**: This will affect all users!
>
> | Environment | Status | Action Required |
> | --- | :---: | --- |
> | Development | Ready | None |
> | Staging | Pending | Test first |
> | Production | Not Ready | Wait for approval |
>
> - [x] Complete preliminary checks
> - [ ] Schedule deployment window
> - [ ] Notify stakeholders

---

## End of Reference

This document covers comprehensive pure markdown syntax for testing renderers.

**Note**: This reference excludes HTML support and focuses on pure markdown syntax only.

Last updated: 2024
