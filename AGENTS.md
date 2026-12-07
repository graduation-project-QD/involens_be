AGENTS.md

Purpose

This file defines the mandatory working rules for Codex when analyzing, predicting, and implementing changes in this repository.

Mandatory Clarification Before Coding
Before writing or modifying any code:

Review the request and identify every unclear, missing, conflicting, or uncertain requirement.

Ask the user about all unclear points.

Do not make assumptions.

Do not invent missing business rules, technical requirements, field values, validation rules, API behavior, database behavior, or error-handling behavior.

Do not start implementation until the user has answered the required questions.

When information is insufficient to complete the task, stop and ask for clarification.

Analysis and Approval Workflow
Codex must follow this workflow for every implementation request.

Step 1: Analyze the problem

Before coding, provide an analysis that includes:
The problem to be solved.
The expected behavior.
The relevant actors or components.
Known constraints.
Missing or uncertain information.

Step 2: Identify use cases

Describe the applicable use cases

Do not invent use cases that are not supported by the user's request. Ask the user when a use case is unclear.

Step 3: Propose an implementation approach

Before making changes, present:
The proposed solution.
The implementation flow.
The files expected to be modified.
Important design decisions.
Potential risks or dependencies.

Step 4: Wait for explicit approval

Do not write, modify, delete, or generate code until the user explicitly accepts the proposed approach.
Silence, partial answers, or answers to clarification questions do not automatically count as approval.

Step 5: Implement only the approved scope

After approval:
Implement only the accepted solution.

Do not expand the scope.

Do not add unrelated improvements.

Do not refactor unrelated code.

Do not introduce new architecture, libraries, dependencies, configuration, or behavior without approval.

If a new uncertainty appears during implementation, stop and ask the user before continuing.

File Creation Rules
Do not create any file that was not explicitly requested or included in the approved implementation plan.

Before creating an additional file, ask the user for approval.

Do not rename, move, or delete existing files without explicit approval.

No Arbitrary Implementation
Do not add behavior merely because it is common, recommended, or convenient.

When any of these are needed but not defined, ask the user first.

Clean Code Requirements
All implemented code must follow clean-code principles.

Mandatory requirements:

Use clear and meaningful names.

Keep functions focused on one responsibility.

Avoid duplicated logic.

Avoid unnecessary complexity.

Avoid deeply nested conditions when a clearer structure is possible.

Keep business logic separate from transport, persistence, and infrastructure concerns where the existing architecture supports that separation.

Follow the repository's existing conventions and architecture.

Do not introduce a new coding style that conflicts with the current project.

Handle errors explicitly according to approved requirements.

Do not leave unused code, imports, variables, or commented-out code.

Do not hardcode business values ​​unless the user explicitly approves them.

Function Comment Requirements
Every function or method must have a comment that explains its business responsibility.

The comment must describe:

What business operations the function performs.

The meaning of important inputs, when necessary.

