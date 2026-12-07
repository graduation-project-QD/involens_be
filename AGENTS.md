# AGENTS.md

## 1. Core Principles

- Never infer or invent business rules, technical requirements, validation logic, API specifications, database behaviors, or error-handling mechanisms.
- Ask the user for clarification regarding any ambiguities, missing requirements, or conflicting instructions before beginning implementation.
- Review existing, relevant source code before proposing any changes.
- Adhere to the architecture, conventions, and implementation patterns already established within the repository.

## 2. Mandatory Implementation Process

For every implementation request, follow these steps:

1. **Analysis:** Identify the problem, expected behavior, relevant components, affected modules, constraints, and any unresolved requirements.
2. **Define Use Cases:** Determine the "happy path" (successful flow), alternative flows, validation rules, failure scenarios, and integration behaviors (if applicable).
3. **Proposal:** Present the solution, implementation plan, affected files, new files to be created, design decisions, risks, and dependencies.
4. **Obtain Approval:** Secure explicit approval for the proposed plan before writing or modifying any source code. Clarifying responses or silence do not constitute approval.
5. **Implementation:** Proceed only within the scope of the approved plan.
6. **Verification:** Review the changes, execute relevant tests, and perform necessary checks. Report the results, including any limitations encountered during the verification process.

Do not proceed with implementation if requirements remain unclear or if approval has not been granted.

## 3. Architectural and Implementation Principles

- Prioritize an architecture that is simple, maintainable, and aligned with the actual requirements and scale of the system.
- Adhere to the KISS (Keep It Simple, Stupid) and YAGNI (You Ain't Gonna Need It) principles. Avoid overengineering, premature optimization, or the creation of unnecessary layers of abstraction.
- Do not introduce technologies, design patterns, frameworks, or complex dependencies unless there is a valid justification and explicit approval.
- Implement the smallest possible changes that still fully satisfy the approved requirements.
- Do not arbitrarily modify existing source code or perform unrelated refactoring.
- Maintain existing behavior and backward compatibility, unless such changes have been explicitly approved.
- Reuse existing components and implementation patterns whenever appropriate.
- Prioritize readability, maintainability, correctness, and operational simplicity.

## 4. Scope and File Management

- Modify only those files that fall within the approved scope.
- Create new files only when explicitly required or as part of an approved plan.
- Do not rename, move, or delete files without explicit approval.
- Do not perform refactoring, add features, introduce dependencies or configurations, or alter the architecture in ways unrelated to the current requirements. If new requirements arise, uncertainties emerge, or the scope changes, pause, explain the impact, and obtain approval before proceeding.

## 5. Code Quality

- Use clear, meaningful names and ensure functions are focused on a single responsibility. Prioritize simple, readable solutions; avoid redundant logic, unnecessary abstractions, and excessive nesting.
- Separate business logic from transport, storage, and infrastructure layers, in accordance with the existing architecture.
- Adhere to established naming conventions, package structures, coding styles, and error-handling practices.
- Handle errors explicitly, in line with approved requirements.
- Do not hardcode unapproved business values; ensure no dead code, unused imports, or unused variables remain.

## 6. Documentation and Logging

### Comments

- Every new or modified function or method must include a concise comment describing its responsibility, expected outcome, and any significant side effects.
- Explain key inputs where necessary. Focus on the purpose and business intent rather than merely restating the implementation details.

### Logging

- Every new or modified function or method must include meaningful execution logs.
- Log the start of execution, key decisions, successful completion, validation errors, and any failed operations. Follow the existing logging framework, using appropriate log levels and contextual identifiers.
- Avoid redundant or excessive logging, and ensure that no secrets or sensitive data are exposed.

## 7. Verification and Handover

- Verify that the implementation meets the approved requirements, without any extraneous changes.
- Run tests, builds, syntax checks, and other relevant validations using the project’s existing tooling.
- Provide a summary of the changes, affected files, verification results, and any remaining risks or limitations. Never claim that tests which have not been performed, or which have failed, have passed.
