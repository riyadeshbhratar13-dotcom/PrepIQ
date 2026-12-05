# To review, then delete this folder

`riya-frontend/` holds the pages from commit 55086c8 ("7Th") that differ from `frontend/`.
They are kept so no work is lost. The app and Docker use only `frontend/`.

Compare, for example:

    git diff --no-index frontend/dashboard.html review/riya-frontend/dashboard.html

Move the changes you want into `frontend/`, then delete `review/`.
