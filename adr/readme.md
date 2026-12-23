## Architectural Decision Records

An Architectural Decision (AD) is a justified software design choice that addresses a functional or non-functional requirement that is architecturally significant. An Architecturally Significant Requirement (ASR) is a requirement that has a measurable effect on a software system’s architecture and quality. An Architectural Decision Record (ADR) captures a single AD and its rationale; the collection of ADRs created and maintained in a project constitute its decision log. All these are within the topic of Architectural Knowledge Management (AKM), but ADR usage can be extended to design and other decisions (“any decision record”).
(source : https://adr.github.io/)

To know more about how an ADR can be identified and described, see the reference
repository:

- Repository: https://github.com/architecture-decision-record/architecture-decision-record
- Templates overview: https://adr.github.io/adr-templates/

In Klaw perspective, create a new ADR in this directory using the **Michael Nygard
template** (the most widely adopted, simple format: Title / Status / Context / Decision /
Consequences — the structure `0001-permission-role-model.md` follows):

https://architecture-decision-record.github.io/en-001/templates/decision-record-template-by-michael-nygard/

In-repo copy: `locales/en/templates/decision-record-template-by-michael-nygard/index.md`
in the repository above. Name files `NNNN-short-title.md` (e.g. `0001-permission-role-model.md`).

## Klaw ADR conventions

- **Status lifecycle**: `Proposed` -> `Accepted` (after review) → `Deprecated` or `Superseded` (point to the superseding ADR number). Keep the status line current.
- **Immutable by default**: once Accepted, do not rewrite the original content. Amend by appending new dated information, or supersede with a new numbered ADR — do not edit history silently.
- **One decision per ADR**: split bundled decisions into separate numbered files.
- **Timestamps**: date anything that may change over time (costs, schedules, vendor terms).
