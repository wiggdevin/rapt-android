# Data safety answers

**DRAFT. Not approved and not submitted.** Devin confirms the facts, then a lawyer checks it against the final privacy policy. The two must say the same thing.

## What counts

Google counts data the app sends off the device, including through a web view whose content the developer controls. The app shows `raptcards.com`, so **everything the site collects inside the app counts**. Data that stays on the device does not. Passing data to a company that processes it for us (a service provider) is not "sharing". Card details that a payment service collects directly, and that we never see, are not declared. Source: [Provide information for the Data safety section](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en).

The answers below assume the storefront and photo personalization are live. **If the app is submitted before then, remove the rows that do not apply yet and update the form before switching them on.**

## Overview questions

| Question | Draft answer | Basis |
|---|---|---|
| Does the app collect or share any of the required user data types? | Yes | Orders made on the site inside the app |
| Is all collected data encrypted in transit? | Yes | The app refuses cleartext; the site is https only |
| Can users request that their data is deleted? | Yes | Planned order and photo deletion. **Confirm it is live and give its web address.** |

## Data collected

"Shared" is No in every row, provided each vendor acts only as our service provider. **Confirm for each vendor.** None of it is processed only in memory.

| Google data type | What it is here | Required or optional | Purposes |
|---|---|---|---|
| Name | Buyer and recipient on an order | Required to order | App functionality |
| Email address | Order confirmation, shipping and deletion receipts | Required to order | App functionality, Developer communications |
| Address | Delivery address | Required to order | App functionality |
| Purchase history | Orders, refunds and disputes | Required to order | App functionality, Fraud prevention, security and compliance |
| Photos | Photos a buyer uploads for a personalized card | Optional | App functionality, Personalization |
| Other info (personal info) | Dates a buyer adds to a personalized card | Optional | App functionality, Personalization |
| App interactions | Web server request logs: page address (a card link includes its code), time and IP address | Required | App functionality, Fraud prevention, security and compliance |

The last row is the cautious reading. Google has no type for plain server logs. **Lawyer to confirm.**

## Not declared, and why

| Data | Why |
|---|---|
| Camera picture | Used on the phone to find the card. Not saved or sent. Uploaded photos are a separate row above. |
| Card number and other payment details | Collected directly by the payment service. We never receive them. |
| Location, microphone audio, contacts, files | The app cannot use them: the permissions are absent, and page requests for location or the microphone are denied. |
| Advertising ID | Permission absent; the build check fails if one appears. |
| Crash logs, diagnostics, analytics | The app contains no analytics or crash-reporting tool. **Confirm the site has none either.** |

## Devin to confirm

1. Which of these are live on submission day: storefront, photo upload, dates, accounts. If accounts are live, add User IDs with the purpose Account management, and Google also requires an in-app and a web route to delete the account.
2. Whether checkout asks for a phone number. If it does, add Phone number.
3. Whether buyers can write a message for the card. If they can, add Other user-generated content.
4. Every vendor that receives order data or photos (hosting, print, email, image processing), and that each contract limits it to working for us.
5. Photo retention. The approved plan is up to 12 months after delivery, deleted at once on request or refund.
6. The target age group. A card can be watched by a child, and choosing any group under 13 brings in Google's Families rules. The site's draft policy says accounts and purchases are for adults.
7. Whether anything sold in the app is digital only. Printed cards are physical goods and use normal checkout. A digital-only card could fall under Google Play's billing rules.
