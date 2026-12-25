// SPDX-License-Identifier: MIT
pragma solidity 0.8.26;

import {ERC1155} from "@openzeppelin/contracts/token/ERC1155/ERC1155.sol";
import {ERC1155Supply} from "@openzeppelin/contracts/token/ERC1155/extensions/ERC1155Supply.sol";
import {ERC1155URIStorage} from "@openzeppelin/contracts/token/ERC1155/extensions/ERC1155URIStorage.sol";

contract BrokerchainNFT is ERC1155Supply, ERC1155URIStorage {
    uint256 private _lastTokenId;

    error EmptyMetadataURI();
    error InvalidQuantity();

    constructor() ERC1155("") {}

    /// @notice Creates a new token ID with a fixed initial quantity and metadata URI.
    /// @param metadataURI URI of the ERC-1155 metadata JSON for this token ID.
    function mint(string calldata metadataURI, uint256 quantity) external returns (uint256 tokenId) {
        if (bytes(metadataURI).length == 0) revert EmptyMetadataURI();
        if (quantity == 0) revert InvalidQuantity();

        tokenId = ++_lastTokenId;
        _setURI(tokenId, metadataURI);
        _mint(msg.sender, tokenId, quantity, "");
    }

    function uri(uint256 tokenId) public view override(ERC1155, ERC1155URIStorage) returns (string memory) {
        return super.uri(tokenId);
    }

    function _update(address from, address to, uint256[] memory ids, uint256[] memory quantities)
        internal
        override(ERC1155, ERC1155Supply)
    {
        super._update(from, to, ids, quantities);
    }
}
