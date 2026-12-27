#!/bin/bash -ae

# deploy a cronus package via an agent
#
# ex: deploy_cronus.sh 871 "http://repository.qa.ebay.com/nexus/ebay.paas.releases/Old-PaaS/reparo/0.1.871qa/reparo-0.1.871qa.unix.cronus" "http://repository.qa.ebay.com/nexus/servertools/ibm/jdk-linux/1.6.0.IBM_J9/JDK-1.6.0_IBM_J9.unx.cronus" ph-wv00-cmp03.phx.qa.ebay.com
#

###########################################
# argument parsing and validation
###########################################

EXPECTED_ARGS=4

# check the number of args
if [[ $# -ne $EXPECTED_ARGS ]]
then
        echo "Usage: `basename $0` <buildid> <cronus-url> <java-url> <agent-url>"
        exit -1
fi

echo "Attempting to deploy cronus PaaS build $1 package $2 via agent $4..."
echo ""

BUILD=$(echo $1 | sed -e 's/\/$//')
CRONUS=$(echo $2 | sed -e 's/\/$//')
JAVA_PKG=$(echo $3 | sed -e 's/\/$//')
AGENT=$(echo $4 | sed -e 's/\/$//')
SERVICE_NAME=".reparo"
MANIFEST="{ \"package\": [\"$CRONUS\", \"$JAVA_PKG\"] }";
ACTIVATE="{ \"manifest\": \"manifest-$BUILD\" }";

x=1
while [ $x -le 10 ]
do
    if curl -s --head $CRONUS | head -n 1 | grep "HTTP/1.[01] [23].." 2> /dev/null; then
        echo "Cronus files copied to nxrepository.  Uploading manifest." 
        x=$(( $x + 99 ))
        sleep 5
    else
        echo "Awaiting Cronus sync: $CRONUS"
        x=$(( $x + 1 ))
        sleep 20
    fi
done

echo $MANIFEST > manifest.json
echo $ACTIVATE > activate.json

curl -k -X POST -H "Authorization:Basic YWdlbnQ6dG95YWdlbnQ=" -H "content-type:application/json" -d @manifest.json https://$AGENT:12020/services/$SERVICE_NAME/manifests/manifest-$BUILD

echo "Manifest uploaded, awaiting upload and creation"
sleep 10

## Wait for the manifest to be uploaded
x=1
while [ $x -le 10 ]
do
    if curl -k -X GET -H "Authorization:Basic YWdlbnQ6dG95YWdlbnQ=" -H "content-type:application/json" https://$AGENT:12020/services/$SERVICE_NAME/manifests/manifest-$BUILD 2> /dev/null | grep -q -i "\"progress\": 100" ; then
        echo "Manifest upload 100% complete.  Activating manifest." 
        curl -k -X POST -H "Authorization:Basic YWdlbnQ6dG95YWdlbnQ=" -H "content-type:application/json" -d @activate.json https://$AGENT:12020/services/$SERVICE_NAME/action/activatemanifest
        echo "Manifest activated"
        x=$(( $x + 99 ))
        sleep 5
    else
        echo "Awaiting manifest creation..." 
        x=$(( $x + 1 ))
        sleep 10
    fi
done

echo ""
echo "Finished. Verify URLs..."
echo "http://$AGENT:8080/admin/v3console/ValidateInternals"
echo "http://$AGENT:8080/"
