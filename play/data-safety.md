# Data safety answers

**DRAFT. Not approved and not ready to submit.** The owner confirms the facts, then a lawyer checks the answers against the final privacy policy. The two must say the same thing.

"**Pending owner verification**" means nobody has shown evidence for an answer yet. The words after it say what evidence is needed. Do not enter a pending answer in the Play Console.

## What counts

- **Collected** means sent off the device by the app, including through a web view whose content the developer controls. The app shows `raptcards.com`, so what the site collects inside the app counts.
- Data processed only on the device is not collected. Handing it to another app can still be sharing.
- Passing data to a company that processes it for us, on our instructions, is not sharing.
- Payment details are left out only if the payment service collects them directly from the user, under its own terms, and the app never has access to them.

Source: [Provide information for the Data safety section](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en).

## Overview questions

| Question | Draft answer | Evidence |
|---|---|---|
| Does the app collect any of the required data types? | Yes, once orders can be placed in the app | Checkout asks for name, email and postal address |
| Does the app share any of them? | **Pending owner verification** | Vendor list and contract terms |
| Is all collected data encrypted in transit? | **Pending owner verification** | The app itself refuses unencrypted connections. Transfers from the site to vendors have not been checked. |
| Can users request that their data is deleted? | **Pending owner verification** | A working request route. Deletion is planned, not shown to work. |

Three kinds of deletion need separate answers: an account (if accounts exist, Google requires [deletion in the app and on the web](https://support.google.com/googleplay/android-developer/answer/13327111?hl=en)), an order record, and an uploaded photo.

## Data the app may collect

These are candidates, based on the planned storefront and personalization. For every row, whether it is shared, how long it is kept and whether it is held only in memory are **pending owner verification**.

"Optional" here answers Google's question about the whole app. A person can watch a card without ordering, so data needed only for an order is optional for the app, even though the order form requires it. Confirm this reading before submitting.

| Google data type | What it is here | Optional for the app | Likely purpose | Still to verify |
|---|---|---|---|---|
| Name | Buyer and recipient | Yes | App functionality | Where in checkout it is entered |
| Email address | Order and delivery messages | Yes | App functionality | Any marketing use, which adds a purpose |
| Address | Delivery | Yes | App functionality | Where in checkout it is entered |
| Purchase history | Orders and refunds | Yes | App functionality | Any fraud-check use, which adds a purpose |
| Photos | A photo the buyer picks or takes for a personalized card | Yes | App functionality, Personalization | That it is live, and which vendors process it |
| Other info (personal info) | Dates on a personalized card | Yes | App functionality, Personalization | That dates are collected at all |
| App interactions | Pages requested, as seen by the web host | No | App functionality | What the host logs and for how long |

## Needs an inventory of the live site first

Classify each of these by how it is really used. None can be answered from the app's code.

- **Server logs.** Each page request shows the host an IP address, a time and the page address. A card link contains its code.
- **Location worked out from an IP address.** The app has no location permission, but that does not show the site never does this.
- **Cookies and other identifiers** set by the site or its vendors.
- **Analytics and error reporting** on the site.
- **Payment data**: what the provider collects itself, and what it sends back to Rapt.
- **External browsers and apps.** Eligible external HTTPS links can pass their full URL to a browser or another installed app. Older WebViews can also hand site navigation to an external handler. Check the destinations and any card codes, order references, personal information or other identifiers included in those URLs. Assess each transfer and any applicable sharing exception.
- **Google Scene Viewer.** When a scene opens, the viewer receives the model URL and any supplied title and supported viewing options. Verify which launch cards use it, what those values contain, which hosts receive model requests and whether any transfer counts as sharing.

## What the app itself does today

These come from the app's code and its built packages in the release pipeline pull request. They describe the native app, not the site.

| Area | Fact |
|---|---|
| Camera | Used for live AR, only by `https://raptcards.com`. The native app does not store or send live frames. What the site does with them: **pending owner verification**, by checking the player that ships. |
| Photos and files | The app **can** use files the user chooses. A file input in the page opens the system picker or the camera app. A photo taken this way is saved in the app's own `Pictures` folder on external storage and given to the page, which can upload it. Other apps with the storage permission can read that folder on Android 9 and earlier, and some still can on Android 10. The app has no broad storage permission. |
| Microphone, location, contacts | No permission. Page requests for the microphone or location are denied. |
| Advertising ID | No permission. The build check fails if one appears. |
| Analytics and crash reports | None in the native app. |
| Local storage | The site can keep cookies and web storage on the device. Android backup is off. |

## Owner decisions

The open list is in [README.md](README.md#decisions-for-the-owner). Printed cards are physical goods and use normal checkout; a digital-only product would need its own check against Google's [payments policy](https://support.google.com/googleplay/android-developer/answer/9858738?hl=en).
