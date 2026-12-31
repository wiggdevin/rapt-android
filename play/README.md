# Google Play submission drafts

**DRAFT. Not approved and not ready to submit.** Nothing here has been uploaded. The owner approves each file before anyone copies it into the Play Console. No workflow reads this folder.

| File | Goes to | Status |
|---|---|---|
| `listing/en-US/title.txt` | Main store listing, app name (30 characters at most) | Draft for the owner |
| `listing/en-US/short-description.txt` | Short description (80 at most) | Draft for the owner |
| `listing/en-US/full-description.txt` | Full description (4,000 at most) | Draft for the owner |
| `data-safety.md` | App content, Data safety | Draft for the owner, then a lawyer |

## Submission gates

Do not submit while any of these is open. The first three returned 404 when the Studio Lead checked on 31 December 2026.

| Gate | Why |
|---|---|
| `https://raptcards.com/privacy` is live and final | Google requires a privacy policy, and the listing links to it. |
| `https://raptcards.com/help` is live and final | The listing links to it. |
| `https://raptcards.com/.well-known/assetlinks.json` is live, and App Links are verified on a phone | Card links open in the app only once this works. Returning to the app after checkout also needs the order page address added to the app. |
| Every "Pending owner verification" answer in `data-safety.md` is settled | A wrong answer is a policy violation. |
| The app has been run on real phones | No device test has been done yet. |

## Check before approving the listing

Remove any line that is not true on the day it is submitted.

| Line | Must be true first |
|---|---|
| "Point your phone at the card and the picture ... comes to life" | Confirmed on a phone, in the app, with a launch card. |
| "You do not need to sign up or enter any details to watch" | Still true of the site. |
| "Browse the cards and order a printed one" | The storefront and checkout are live. |
| "If you choose to add a photo ... it is uploaded and may be stored" | Photo personalization is live. If it is not, remove the sentence. |
| "On phones with Google Scene Viewer available ..." | Confirm that a launch card uses Scene Viewer and test its actual viewing mode on compatible phones with and without ARCore. Remove the 3D claim if the launch links are AR-only. Remove both Scene Viewer sentences if no launch card uses it. |

The listing does not say that camera images stay on the phone. The website's code decides that, so it can be added once the player that ships has been checked, and only about the live AR view.

## Still needed for the listing

- Feature graphic: 1024x500, JPEG or 24-bit PNG without alpha, from real card artwork.
- At least 2 screenshots from the real app, and up to 8 for phones.

## Decisions for the owner

These stay open. Nobody should fill them in from this repository.

1. Developer name, support email and the final privacy policy address.
2. How a customer asks for deletion, how long data is kept, the exceptions, and who answers. If accounts can be created, deletion must work both in the app and on the web.
3. Target age groups, and whether the product is aimed at children.
4. Answers to the content rating questionnaire.
5. Checkout provider, how it is built in, and what payment data comes back to Rapt.
6. Every vendor that receives customer data, its contract terms, and its retention and deletion duties.
7. What is offered at launch: personalization fields, accounts, messages, phone numbers, analytics, digital-only products.
8. Photo retention and deletion on refund, with evidence that it works.

Sources: [Preview assets](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en), [Metadata policy](https://support.google.com/googleplay/android-developer/answer/9898842?hl=en), [User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en).
