#!/bin/bash
set -x

if [ $# -ne 1 ]
then
    echo "Usage: `basename $0` <vm_uuid>"
    exit 1
fi

VM_UUID=$1
VM_DIR=/var/lib/nova/instances
VM_XML=libvirt.xml
TMP_FILE=/tmp/fsckoptions
TIMESTAMP=$(date +%Y-%m-%d)
LOG_FILE=/var/log/vm_remediation
LOG_PREFIX="$TIMESTAMP $VM_UUID"
declare -i ERROR_COUNT=0


PRINTING ()
{
    echo "$1"
    echo "$LOG_PREFIX $1" >> $LOG_FILE
}

CHECK_RESULT ()
{
    if [ $? -eq 0 ]; then
        PRINTING "Success - $1"
    else
        PRINTING "Failed - $1"
        ERROR_COUNT=$ERROR_COUNT+1
    fi
}

INJECT_TMP_FILE ()
{
    echo "-y" > ${TMP_FILE}
    virt-copy-in -d ${VM_DOMAINNAME} ${TMP_FILE} /
    CHECK_RESULT "Inject fsckoptions file"
}

MODIFY_RCS_FILE ()
{
    virt-edit -d ${VM_DOMAINNAME} /etc/default/rcS -e 's/#FSCKFIX/FSCKFIX/'
    virt-edit -d ${VM_DOMAINNAME} /etc/default/rcS -e 's/FSCKFIX=no/FSCKFIX=yes/'
    CHECK_RESULT "Update /etc/default/rcS file"
}

MODIFY_FSTAB_FILE ()
{
    DISK_NAMES=$(grep "device=\"disk\"" -A 3 ${VM_LIBXML} | grep  'target' | grep -o 'dev=.*/>' | grep -o '\".*\"' | tr -d '\"')
    for DISK_NAME in $DISK_NAMES;do
        if [ "$DISK_NAME" != "vda" ]; then
            pattern="s/\/dev\/$DISK_NAME/#\/dev\/$DISK_NAME/"
            virt-edit -d ${VM_DOMAINNAME} /etc/fstab -e "$pattern"
        fi
    done
    virt-edit -d ${VM_DOMAINNAME} /etc/fstab -e 's/UUID/#UUID/'
    CHECK_RESULT "Update /etc/fstab file"
}

UPDATE_SOURCE_LIST ()
{
    if [ "$(grep -q 'precise-updates precise-updates main' /etc/apt/sources.list)" = "" ]; then
        echo "deb http://installsvc.vip.phx.ebay.com/images/ubuntu/precise-updates precise-updates main" >> /etc/apt/sources.list
        apt-get update
    fi
}

PRINTING "Start autofsck remediation for VM $VM_UUID"
export DEBIAN_FRONTEND=noninteractive
apt-get install -y libguestfs-tools
apt-get install -y guestfish
GUESTFISH_PATH=`which guestfish`
UPDATE_SOURCE_LIST
update-guestfs-appliance
if [ $? -ne 0 ] || [ "$GUESTFISH_PATH" = "" ]; then
    PRINTING "WARNNING: Failed to update-guestfs-appliance"
fi

VM_LIBXML=$(find ${VM_DIR} -iname ${VM_XML} -exec grep -l ${VM_UUID} {} \;)
#echo ${VM_LIBXML}
#/var/lib/nova/instances/e9983617-6edc-4418-9353-5a765b81c3db/libvirt.xml
if [ "${VM_LIBXML}" = "" ]; then
    echo "ERROR: Can not find VM ${VM_UUID} on this HV"
    exit 1
fi

VM_DOMAINNAME=$(grep instance ${VM_LIBXML} | grep name | grep -o '>.*<'| tr -d '>' | tr -d '<')
#echo ${VM_DOMAINNAME}
#instance-000953cb

VM_OS=$(virt-cat -d ${VM_DOMAINNAME} /etc/issue)
if [ $? != 0 ] || [ "$VM_OS" = "" ]; then
    PRINTING "ERROR: Failed to find VM_OS"
    PRINTING "Autofsck remediation for VM ${VM_UUID} failed"
    exit 1
elif [[ ${VM_OS} =~ [U|u]buntu ]]; then
    #echo "VM_OS is Ubuntu"
    MODIFY_RCS_FILE
    MODIFY_FSTAB_FILE
elif [[ ${VM_OS} =~ [R|r]ed ]]; then
    #echo "VM_OS is Redhat"
    INJECT_TMP_FILE
    MODIFY_FSTAB_FILE
elif [[ ${VM_OS} =~ [C|c]ent[O|o][S|s] ]]; then
    #echo "VM_OS is CentOS"
    INJECT_TMP_FILE
    MODIFY_FSTAB_FILE
else
    PRINTING "Unknown error"
    exit 1
fi

if [ $ERROR_COUNT -eq 0 ]; then
    PRINTING "Autofsck remediation for VM ${VM_UUID} completed"
    exit 0
else
    PRINTING "Autofsck remediation for VM ${VM_UUID} failed"
    exit 1
fi

set +x
