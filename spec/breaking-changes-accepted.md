# Accepted breaking changes

`oasdiff breaking --err-ignore` reads this file. A line that contains the HTTP method, the path and oasdiff's
description of the change makes that one change non-fatal. Add the line in the same pull request as the breaking
change — this file is owned (`.github/CODEOWNERS`), so the change gets an owner's review.

Copy the description from the failing CI step. Example of a line:

    2026-12-21 PUT /admin/cms/article/update removed the request property 'status'

## Accepted
