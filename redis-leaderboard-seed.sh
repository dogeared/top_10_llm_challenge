#!/bin/bash

# Check if all required parameters are provided
if [ $# -ne 3 ]; then
    echo "Usage: $0 <number_of_entries> <event_name> <date_yyyy-mm-dd>"
    exit 1
fi

NUM_ENTRIES=$1
EVENT_NAME=$2
DATE=$3

# Validate date format
if ! date -j -f "%Y-%m-%d" "$DATE" > /dev/null 2>&1; then
    echo "Error: Invalid date format. Use yyyy-mm-dd"
    exit 1
fi

# Function to generate random username
generate_username() {
    echo "seed_user_$(cat /dev/urandom | LC_ALL=C tr -dc 'a-z0-9' | fold -w 8 | head -n 1)"
}

# Function to generate random UUID
generate_uuid() {
    uuidgen | tr '[:upper:]' '[:lower:]'
}

# Generate entries
for ((i=1; i<=NUM_ENTRIES; i++)); do
    USERNAME=$(generate_username)
    KEY="complete:${EVENT_NAME}:github:${USERNAME}"

    # Generate random time on the given date
    HOUR=$(printf "%02d" $((RANDOM % 24)))
    MINUTE=$(printf "%02d" $((RANDOM % 60)))
    SECOND=$(printf "%02d" $((RANDOM % 60)))
    TIMESTAMP="${DATE}T${HOUR}:${MINUTE}:${SECOND}.000Z"

    COMPLETION_ID=$(generate_uuid)

    VALUE="{\"timestamp\":\"${TIMESTAMP}\",\"verifyUrl\":\"https://gitlab.com/dogeared/abcdefg/-/raw/main/complete.json\",\"completionId\":\"${COMPLETION_ID}\",\"prizeInfo\":{\"orderId\":\"BLK-CX-CN16804709\",\"poNumber\":\"PO-56387a1d-f106-454a-bd86-aba6b0d6082d\",\"claimId\":\"3099280-1\",\"claimLink\":\"https://snyk.stage-claim.egifterrewards.com/claim/gift/2261dfc3-12f0-4b48-9134-04357e522d20/ICJJXA8HX1FBUl9eAlQCWEVTUlUfAx1AWEZSXFIDXg4ACBVMVVoPBQ8DRFZaRFAA0?lang=en-US\",\"claimLinkChallengeAnswer\":\"YAV8FXDY6N\"}}"

    echo "SET ${KEY} '${VALUE}'"
done
