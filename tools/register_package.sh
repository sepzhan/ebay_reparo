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

echo "Attempting to register for version $1 ..."
echo ""

SERVICE="reparo"
VERSION=$(echo $1 | sed -e 's/\/$//')
CRONUS_FILE="iceoutput/reparo-$VERSION.ubuntu.cronus"
AUTH_HEADER="Authorization:Basic c3RhdGVzZXJ2ZXI6dG95c3RhdGVzZXJ2ZXI="
REGSERVER="https://cmpaas.vip.ebay.com/swdeploy/v2/packages"

package="reparo-$VERSION.ubuntu.cronus"
externalIdRoot='https://os-object.vip.ebayc3.com/packages/'

checksum=`md5sum $CRONUS_FILE | awk '{print $1}'`
timeStamp=`date -R`
buildHost=`hostname`
description="Packaged by Reparo"
externalId="$externalIdRoot$package"


metaData_json="{\\\"packageType\\\":\\\"Application\\\",\\\"packageDetails\\\":{\\\"package Name\\\":\\\"reparo\\\",\\\"version\\\":\\\"$VERSION\\\",\\\"createdBy\\\":\\\"Dumbledore\\\",\\\"timeStamp\\\":\\\"$timeStamp\\\",\\\"Cronus Link\\\": \\\"$externalId\\\",\\\"contactDL\\\":\\\"DL-eBay-CIE-Datacenter-Automation@ebay.com\\\",\\\"buildHost\\\":\\\"$buildHost\\\",\\\"checksum\\\":{\\\"value\\\":\\\"$checksum\\\",\\\"algorithm\\\":\\\"MD5\\\"}}}"
package_json="{
    \"name\": \"$SERVICE\",
    \"type\": \"static\",
    \"versions\": {
        \"$VERSION\": {
            \"status\": \"available\",
            \"externalId\": \"$externalId\",
            \"description\": \"$description\",
            \"metaData\": \"$metaData_json\"
        }
    }
}"

curl -k -X POST -H "content-type:application/json" -d "$package_json" $REGSERVER





