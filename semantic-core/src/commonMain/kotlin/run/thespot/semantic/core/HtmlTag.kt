package run.thespot.semantic.core

/**
 * Semantic HTML element tags supported by the zero-cloaking contract.
 *
 * Each tag names the HTML element a semantic node serializes to, keeping build-time static HTML
 * and runtime semantic nodes aligned so crawlers and users receive the same document structure.
 *
 * @property htmlName Lowercase HTML tag name emitted during serialization.
 * @property isVoid Whether the HTML element is a void element that must not emit a closing tag.
 */
enum class HtmlTag(val htmlName: String, val isVoid: Boolean = false) {
    Main("main"),
    Header("header"),
    Nav("nav"),
    Section("section"),
    Article("article"),
    Aside("aside"),
    Footer("footer"),
    H1("h1"),
    H2("h2"),
    H3("h3"),
    H4("h4"),
    H5("h5"),
    H6("h6"),
    P("p"),
    Span("span"),
    Div("div"),
    Ul("ul"),
    Ol("ol"),
    Li("li"),
    A("a"),
    Button("button"),
    Img("img", isVoid = true),
    Input("input", isVoid = true),
    Textarea("textarea"),
    Form("form"),
    Label("label"),
    Select("select"),
    Option("option"),
    Table("table"),
    Thead("thead"),
    Tbody("tbody"),
    Tr("tr"),
    Th("th"),
    Td("td"),
    Figure("figure"),
    Figcaption("figcaption"),
}
