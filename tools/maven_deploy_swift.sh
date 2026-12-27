#!/bin/bash -ae

export PATH=/usr/local/bin:$PATH

# deploys package to the swift repositories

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

SERVICE="reparo"
BUILD=$(echo $1 | sed -e 's/\/$//')

if [[ "$BUILD" == "1.0.1" || "$BUILD" == "1.0.SNAPSHOT" ]]
then
        echo "Build $BUILD is a dev build, not uploading."
        exit 0
fi

username='_REPARO_READONLY'
PASSWORD='emVtdVh6ZkQkMVF2MTJVRg=='

#create sessionid
sessionID=`curl -X POST --insecure https://www.paashead.stratus.ebay.com/identityservice/v1/authenticate/DEV/$username -H "authorization: $PASSWORD"|jq '.data.sessionID'`
sessionID="${sessionID%\"}"
sessionID="${sessionID#\"}"

VERSION=$BUILD
CRONUS_FILE="iceoutput/reparo-$VERSION.ubuntu.cronus"
CRONUS_PROP="iceoutput/reparo-$VERSION.ubuntu.cronus.prop"
PACKAGE="reparo-$VERSION.ubuntu.cronus"
PROP="reparo-$VERSION.ubuntu.cronus.prop"
externalIdRoot='https://os-object.vip.ebayc3.com/packages/'


#apply for tmp url for cronus FILE
echo 'Apply temp url for cronus package'
echo "curl -X POST --insecure \
          https://cmpaas.vip.ebay.com/swdeploy/swift/generateUploadTempURL \
          -H 'content-type: application/x-www-form-urlencoded' \
          -H 'x-ebay-soa-security-sessionid: ${sessionID}' \
          -H 'x-ebay-soa-security-userid: ${username}' \
          -d swiftPath=%2Fpackages%2F${PACKAGE}"
tmpUrlCronus=`curl -X POST --insecure \
          https://cmpaas.vip.ebay.com/swdeploy/swift/generateUploadTempURL \
          -H "content-type: application/x-www-form-urlencoded" \
          -H "x-ebay-soa-security-sessionid: ${sessionID}" \
          -H "x-ebay-soa-security-userid: ${username}" \
          -d swiftPath=%2Fpackages%2F${PACKAGE}| jq '.swiftTempURL'`
echo "Temp url resp: $tmpUrlCronus"
tmpUrlCronus="${tmpUrlCronus%\"}"
tmpUrlCronus="${tmpUrlCronus#\"}"

echo "Temp url : $tmpUrlCronus"

#upload to swift repo

echo 'uploading cronus package'

curl -X PUT --insecure -T "$CRONUS_FILE" $tmpUrlCronus \
   -H "x-ebay-soa-security-sessionid: ${sessionID}" \
   -H "x-ebay-soa-security-userid: ${userName}"

echo "Uploaded to $externalIdRoot$PACKAGE"

#apply for tmp url for PROP FILE

echo 'Apply temp url for cronus PROP'

tmpUrlProp=`curl -X POST --insecure \
          https://cmpaas.vip.ebay.com/swdeploy/swift/generateUploadTempURL \
          -H "content-type: application/x-www-form-urlencoded" \
          -H "x-ebay-soa-security-sessionid: ${sessionID}" \
          -H "x-ebay-soa-security-userid: ${username}" \
          -d swiftPath=%2Fpackages%2F${PROP}| jq '.swiftTempURL'`
tmpUrlProp="${tmpUrlProp%\"}"
tmpUrlProp="${tmpUrlProp#\"}"

echo "Temp url : $tmpUrlProp"

#upload to swift repo

echo 'Uploading prop file'

curl -X PUT --insecure -T "$CRONUS_PROP" $tmpUrlProp \
   -H "x-ebay-soa-security-sessionid: ${sessionID}" \
   -H "x-ebay-soa-security-userid: ${userName}"

echo "Uploaded to $externalIdRoot$PROP"
