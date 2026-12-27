#!/bin/bash -ae
#
# Register a manifest for reparo
#
# register_manifest.sh 1.0.30
#

###########################################
# argument parsing and validation
###########################################

EXPECTED_ARGS=1

# check the number of args
if [[ $# -ne $EXPECTED_ARGS ]]
then
        echo "Usage: `basename $0` <version>"
        echo " i.e.: `basename $0` 1.0.64"
        exit -1
fi

echo "Attempting to register $1 in $2 for version $3..."
echo ""

SERVICE="reparo"
VERSION=$(echo $1 | sed -e 's/\/$//')

function register() {
    REGISTER="{ \"name\" : \"$SERVICE\", \"versions\" : { \"$VERSION\" : { \"createdby\": \"Dumbledore\", \"packages\" : { \"reparo\" : { \"version\" : \"$VERSION\" }, \"JDK\" : { \"version\" : \"1.8.275_3_openjdk\" } }, \"description\" : \"Cloud Remediation and Migration $VERSION\", \"approvals\" : { \"reparo-p\" : { \"appId\" : \"$1\", \"classOfService\" : \"Production\", \"createdby\": \"snandwani\" }, \"reparo-qa\" : { \"appId\" : \"$1\", \"classOfService\" : \"QA\", \"createdby\": \"snandwani\" }, \"reparo-pp\" : { \"appId\" : \"$1\", \"classOfService\" : \"Pre-Production\", \"createdby\": \"snandwani\" } } } } }"

    echo "Registering manifest $SERVICE $VERSION for $1 to $2."
    echo $REGISTER > rmanifest.json
    curl -k -X POST -d @rmanifest.json -H "content-type:application/json" $2
    echo "Manifests Registered"
}

APPID="urn:ebay-marketplace-consumerid:d74a38c6-0914-4ebc-bd24-8b574f69a108"
#REGSERVER="http://state.vip.lvs.ebay.com:12000/state_hub/manifests"
#REGSERVER="http://sdsmstg-qa-1.stratus.qa.ebay.com/swdeploy/v2/manifests"
REGSERVER="https://cmpaas.vip.ebay.com/swdeploy/v2/manifests"
register $APPID $REGSERVER