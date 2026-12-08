# Wear GPS Tracker

This project was built with the help of AI.

Wear OS app for a watch (tested on Pixel Watch). It reads GPS in the background and posts latitude and longitude to a small HTTP backend. It also registers a Firebase Cloud Messaging token so the backend can push a ping back to the watch.

## What is in here

- `GpsTrackerService` sends location updates to `https://strivetechies.com/gps`
- `GpsFirebaseMessagingService` receives push messages and registers the FCM token at `/register_fcm`
- `BootReceiver` starts tracking again after reboot

The matching server scripts live in [twilio-watch-backend](https://github.com/akira32810/twilio-watch-backend) (`gps_receiver.py`, `gps_monitor.py`, `fcm_sender.py`).

## Setup

1. Open the project in Android Studio and install the Wear OS SDK.
2. Copy `app/google-services.json.example` to `app/google-services.json` and put in your own Firebase Android app key.
3. Create your own release keystore. The signing key is not in this repo.
4. Point `SERVER_URL` in `GpsTrackerService` at your backend if you are not using the hosted one.

No API keys, keystores, or Firebase service-account files are included.
