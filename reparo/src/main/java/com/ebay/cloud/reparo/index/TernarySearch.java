package com.ebay.cloud.reparo.index;

/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */


/**
 * Implementation of ternary search algorithms.
 */
public class TernarySearch {
    private TernaryTree tree;

    private int lastNumberOfReturnValues;
    private DoublyLinkedList sortKeysResult;
    private boolean sortKeysList;
    private StringBuffer sortKeysBuffer;
    private int sortKeysNumReturnValues;

    public TernarySearch(TernaryTree tree) {
        this.tree = tree;
    }

    private int checkNumberOfReturnValues(int numReturnValues) {
        return ((numReturnValues < 0) ? -1 : numReturnValues);
    }

    /**
     * Returns alphabetical list of all keys in the tree starting with the 
     * root. Only keys for nodes having non-null data are included in the list.
     *
     * @param numReturnValues The maximum number of values returned from this method.
     * @return DoublyLinkedList An implementation of a LinkedList that is java 1.1 compatible.
     */
    public DoublyLinkedList matchAll() {
        sortKeysResult = new DoublyLinkedList();
        TernaryNode rootNode = tree.getRoot();
        if (rootNode == null)
            return sortKeysResult;

        allKeysRecursion(rootNode);
        return sortKeysResult;
    }

    /* Returns keys sorted in alphabetical order. Includes currentNode and 
     * all nodes connected to currentNode. Sorted keys will be appended to 
     * end of result list. (result may be empty when this method is invoked, 
     * but may not be null.)
     */
    private void allKeysRecursion(TernaryNode currentNode) {
        if (currentNode == null)
            return;
        allKeysRecursion(currentNode.relatives[TernaryNode.LOKID]);
        if (currentNode.data != null)
            sortKeysResult.addLast(tree.getKey(currentNode));

        allKeysRecursion(currentNode.relatives[TernaryNode.EQKID]);
        allKeysRecursion(currentNode.relatives[TernaryNode.HIKID]);
    }

    /**
     * Returns alphabetical list of all keys in the tree that begin with prefix. Only keys for nodes having non-null data
     * are included in the list.
     *
     * @param prefix          Each key returned from this method will begin with the characters in prefix.
     * @param numReturnValues The maximum number of values returned from this method.
     * @return DoublyLinkedList An implementation of a LinkedList that is java 1.1 compatible.
     */
    public DoublyLinkedList matchPrefix(String prefix, int numReturnValues) {
        sortKeysNumReturnValues = checkNumberOfReturnValues(numReturnValues);
        sortKeysResult = new DoublyLinkedList();
        TernaryNode startNode = tree.getNode(prefix);
        if (startNode == null)
            return sortKeysResult;
        if (startNode.data != null)
        {
            sortKeysResult.addLast(tree.getKey(startNode));
            sortKeysNumReturnValues--;
        }
        sortKeysList = true;
        sortKeysRecursion(startNode.relatives[TernaryNode.EQKID]);
        return sortKeysResult;
    }

    /**
     * Returns alphabetical list of all keys in the tree that begin with prefix. Only keys for nodes having non-null data
     * are included in the list.
     *
     * @param prefix          Each key returned from this method will begin with the characters in prefix.
     * @param numReturnValues The maximum number of values returned from this method.
     * @return String A string representation of all keys matching the argument prefix. Keys are delimited with the newline
     *         char ('\n').
     */
    public String matchPrefixString(String prefix, int numReturnValues) {
        TernaryNode startNode = tree.getNode(prefix);
        if (startNode == null)
            return "";
        sortKeysNumReturnValues = checkNumberOfReturnValues(numReturnValues);
        lastNumberOfReturnValues = sortKeysNumReturnValues;
        sortKeysBuffer = new StringBuffer();
        if (startNode.data != null) {
            sortKeysBuffer.append(tree.getKey(startNode));
            sortKeysBuffer.append(" ");
            sortKeysBuffer.append(TernaryTree.MARKER_HIT_OPEN);
            sortKeysBuffer.append(startNode.data.size());
            sortKeysBuffer.append(TernaryTree.MARKER_HIT_CLOSE);
            sortKeysBuffer.append(" \n");

            sortKeysNumReturnValues--;
        }
        sortKeysList = false;
        sortKeysRecursion(startNode.relatives[TernaryNode.EQKID]);
        int bufferLength = sortKeysBuffer.length();
        if (bufferLength > 0)
            sortKeysBuffer.setLength(bufferLength - 1); // delete the final \n
        lastNumberOfReturnValues = lastNumberOfReturnValues - sortKeysNumReturnValues;
        return sortKeysBuffer.toString();
    }

    /* Returns keys sorted in alphabetical order. Includes currentNode and all nodes connected to currentNode. Sorted keys will
     *  be appended to end of result list. (result may be empty when this method is invoked, but may not be null.)
     */
    private void sortKeysRecursion(TernaryNode currentNode) {
        if (currentNode == null)
            return;
        sortKeysRecursion(currentNode.relatives[TernaryNode.LOKID]);
        if (sortKeysNumReturnValues == 0)
            return;
        if (currentNode.data != null)
        {
            if (sortKeysList)
            {
                sortKeysResult.addLast(tree.getKey(currentNode));
            } else
            {
                sortKeysBuffer.append(tree.getKey(currentNode));
                sortKeysBuffer.append(" ");
                sortKeysBuffer.append(TernaryTree.MARKER_HIT_OPEN);
                sortKeysBuffer.append(currentNode.data.size());
                sortKeysBuffer.append(TernaryTree.MARKER_HIT_CLOSE);
                sortKeysBuffer.append(" \n");
            }
            sortKeysNumReturnValues--;
        }
        sortKeysRecursion(currentNode.relatives[TernaryNode.EQKID]);
        sortKeysRecursion(currentNode.relatives[TernaryNode.HIKID]);
    }

    /**
     * Returns keys sorted in alphabetical order. Includes startNode and all nodes connected to startNode.
     * Number of keys returned is limited to numReturnValues. To get a list that isn't limited in size,
     * set numReturnValues to -1.
     *
     * @param startNode       The top node defining the subtree to be searched.
     * @param numReturnValues The maximum number of values returned from this method.
     * @return DoublyLinkedList An implementation of a LinkedList that is java 1.1 compatible.
     */
    protected DoublyLinkedList sortKeys(TernaryNode startNode, int numReturnValues) {
        sortKeysNumReturnValues = checkNumberOfReturnValues(numReturnValues);
        sortKeysResult = new DoublyLinkedList();
        sortKeysRecursion(startNode);
        return sortKeysResult;
    }

    public String sortKeysString(int numReturnValues) {
        return sortKeysString(tree.getRoot(), numReturnValues);
    }

    /**
     * Returns keys sorted in alphabetical order, returning a result of type String. Includes startNode
     * and all nodes connected to startNode. Number of keys returned is limited to numReturnValues. To get
     * a list that isn't limited in size, set numReturnValues to -1.
     *
     * @param startNode       The top node defining the subtree to be searched.
     * @param numReturnValues The maximum number of values returned from this method.
     * @return String A string representation of keys in alphabetical order.
     */
    public String sortKeysString(TernaryNode startNode, int numReturnValues) {
        if (startNode == null)
            return "";
        sortKeysNumReturnValues = checkNumberOfReturnValues(numReturnValues);
        lastNumberOfReturnValues = sortKeysNumReturnValues;
        sortKeysBuffer = new StringBuffer();
        if (startNode.data != null)
        {
            sortKeysBuffer.append(tree.getKey(startNode));
            sortKeysBuffer.append("\n");

            sortKeysNumReturnValues--;
        }
        sortKeysList = false;
        sortKeysRecursion(startNode);
        int bufferLength = sortKeysBuffer.length();
        if (bufferLength > 0)
            sortKeysBuffer.setLength(bufferLength - 1); // delete the final \n
        lastNumberOfReturnValues = lastNumberOfReturnValues - sortKeysNumReturnValues;
        return sortKeysBuffer.toString();
    }

    private DoublyLinkedList matchAlmostResult; // convenience variable for matchAlmost
    private StringBuffer matchAlmostBuffer; // convenience variable for matchAlmostString
    private boolean matchAlmostListAction; // convenience variable for matchAlmost and matchAlmostString
    private int matchAlmostNumReturnValues; // convenience variable for matchAlmost
    private String matchAlmostKey; // convenience variable for matchAlmost
    private int matchAlmostDiff; // convenience variable for matchAlmost

    /**
     * Returns a list of keys that almost match argument key.
     * Keys returned will have exactly diff characters that do not match the target key,
     * where diff is equal to the last value passed in as an argument to the setMatchAlmostDiff
     * method. If the matchAlmost method is called before the setMatchAlmostDiff method has been
     * called for the first time, then diff = 0.
     *
     * @param key             The target key.
     * @param numReturnValues The maximum number of values returned by this method.
     * @return DoublyLinkedList An implementation of a LinkedList that is java 1.1 compatible.
     */
    public DoublyLinkedList matchAlmost(String key, int numReturnValues, int diff) {
        matchAlmostDiff = diff;
        matchAlmostListAction = true;
        matchAlmostNumReturnValues = checkNumberOfReturnValues(numReturnValues);
        matchAlmostResult = new DoublyLinkedList();
        matchAlmostKey = key;
        matchAlmostRecursion(tree.getRoot(), 0, matchAlmostDiff);
        return matchAlmostResult;
    }

    /**
     * Returns a String representation of keys that almost match argument key.
     * Keys returned will have exactly diff characters that do not match the target key,
     * where diff is equal to the last value passed in as an argument to the setMatchAlmostDiff
     * method. If the matchAlmost method is called before the setMatchAlmostDiff method has been
     * called for the first time, then diff = 0.
     *
     * @param key             The target key.
     * @param numReturnValues The maximum number of values returned by this method.
     * @return String A String representation of keys that almost match the target key. Keys are
     *         delimited by the newline char ('\n').
     */
    public String matchAlmostString(String key, int numReturnValues) {
        matchAlmostDiff = 1;
        matchAlmostListAction = false;
        matchAlmostNumReturnValues = checkNumberOfReturnValues(numReturnValues);
        lastNumberOfReturnValues = matchAlmostNumReturnValues;
        matchAlmostBuffer = new StringBuffer();
        matchAlmostKey = key;
        matchAlmostRecursion(tree.getRoot(), 0, matchAlmostDiff);
        int bufferLength = matchAlmostBuffer.length();
        if (bufferLength > 0)
            matchAlmostBuffer.setLength(bufferLength - 1); // delete the final \n
        lastNumberOfReturnValues = lastNumberOfReturnValues - matchAlmostNumReturnValues;
        return matchAlmostBuffer.toString();
    }

    private void matchAlmostRecursion(TernaryNode currentNode, int charIndex, int d) {
        if ((currentNode == null)
            || (d < 0)
            || (matchAlmostNumReturnValues == 0)
            || (charIndex >= matchAlmostKey.length()))
            return;

        int charComp = CharUtility.compareCharsAlphabetically(matchAlmostKey.charAt(charIndex), currentNode.splitchar);

        // low branch
        if ((d > 0) || (charComp < 0))
            matchAlmostRecursion(currentNode.relatives[TernaryNode.LOKID], charIndex, d);

        //equal branch
        int nextD = (charComp == 0) ? d : d - 1;
        if ((matchAlmostKey.length() == charIndex + 1) && (nextD == 0) && (currentNode.data != null)) {
            // Note: the condition nextD == 0 causes keys to be included in the result only if they have exactly matchAlmostDiff number
            // of mismatched letters
            // If instead the condition nextD >= 0 is used, then all keys having up to and including matchAlmostDiff mismatched letters
            // will be included in the result (including a key that is exactly the same as the target string).
            if (matchAlmostListAction) {
                matchAlmostResult.addLast(tree.getKey(currentNode));
            } else {
                matchAlmostBuffer.append(tree.getKey(currentNode));
                matchAlmostBuffer.append("\n");
            }
            matchAlmostNumReturnValues--;
        }
        matchAlmostRecursion(currentNode.relatives[TernaryNode.EQKID], charIndex + 1, nextD);

        // hi branch
        if ((d > 0) || (charComp > 0))
            matchAlmostRecursion(currentNode.relatives[TernaryNode.HIKID], charIndex, d);
    }
}
