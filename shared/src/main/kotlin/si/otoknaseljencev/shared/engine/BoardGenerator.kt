package si.otoknaseljencev.shared.engine

import si.otoknaseljencev.shared.model.BoardTopology
import si.otoknaseljencev.shared.model.DevCardType
import si.otoknaseljencev.shared.model.HexCoord
import si.otoknaseljencev.shared.model.Port
import si.otoknaseljencev.shared.model.PortType
import si.otoknaseljencev.shared.model.Tile
import si.otoknaseljencev.shared.model.TileType
import kotlin.random.Random

object BoardGenerator {

    private val standardTileTypes: List<TileType> = buildList {
        repeat(4) { add(TileType.GOZD) }
        repeat(3) { add(TileType.HRIB) }
        repeat(4) { add(TileType.PASNIK) }
        repeat(4) { add(TileType.NJIVA) }
        repeat(3) { add(TileType.GORA) }
        add(TileType.PUSCAVA)
    }

    private val standardTokens: List<Int> = listOf(
        2, 3, 3, 4, 4, 5, 5, 6, 6, 8, 8, 9, 9, 10, 10, 11, 11, 12
    )

    private val standardPortTypes: List<PortType> = listOf(
        PortType.SPLOSNO_3_1,
        PortType.ZITO_2_1,
        PortType.RUDA_2_1,
        PortType.SPLOSNO_3_1,
        PortType.VOLNA_2_1,
        PortType.SPLOSNO_3_1,
        PortType.GLINA_2_1,
        PortType.LES_2_1,
        PortType.SPLOSNO_3_1
    )

    fun generateTiles(random: Random = Random.Default): List<Tile> {
        val coords = BoardTopology.tiles
        val shuffledTypes = standardTileTypes.shuffled(random)
        val nonDesertCoords = coords.indices.filter { shuffledTypes[it] != TileType.PUSCAVA }.map { coords[it] }

        val assignedTokens = assignTokensWithoutAdjacentSixEight(nonDesertCoords, random)
        return coords.mapIndexed { idx, coord ->
            val type = shuffledTypes[idx]
            Tile(
                coord = coord,
                type = type,
                numberToken = if (type == TileType.PUSCAVA) null else assignedTokens.getValue(coord)
            )
        }
    }

    private fun assignTokensWithoutAdjacentSixEight(
        nonDesertCoords: List<HexCoord>,
        random: Random
    ): Map<HexCoord, Int> {
        repeat(250) {
            val tokens = standardTokens.shuffled(random)
            val mapping = nonDesertCoords.zip(tokens).toMap()
            if (!hasAdjacentHighNumbers(mapping)) {
                return mapping
            }
        }
        // Fallback deterministic valid layout if random attempts fail
        val orderedTokens = listOf(5, 2, 6, 3, 8, 10, 9, 12, 11, 4, 8, 10, 9, 4, 5, 6, 3, 11)
        val remaining = nonDesertCoords.toMutableList()
        val result = mutableMapOf<HexCoord, Int>()
        // Place 6 and 8 non-adjacently first
        val highTokens = listOf(6, 6, 8, 8)
        val highCoords = mutableListOf<HexCoord>()
        for (coord in remaining) {
            if (highCoords.size == highTokens.size) break
            if (highCoords.none { it in coord.neighbors() }) {
                highCoords.add(coord)
            }
        }
        if (highCoords.size == highTokens.size) {
            highCoords.zip(highTokens).forEach { (c, t) ->
                result[c] = t
                remaining.remove(c)
            }
            val otherTokens = standardTokens.filter { it != 6 && it != 8 }.shuffled(random)
            remaining.zip(otherTokens).forEach { (c, t) -> result[c] = t }
            return result
        }
        return nonDesertCoords.zip(orderedTokens).toMap()
    }

    private fun hasAdjacentHighNumbers(mapping: Map<HexCoord, Int>): Boolean {
        for ((coord, token) in mapping) {
            if (token == 6 || token == 8) {
                for (neighbor in coord.neighbors()) {
                    val nToken = mapping[neighbor]
                    if (nToken == 6 || nToken == 8) {
                        return true
                    }
                }
            }
        }
        return false
    }

    fun generatePorts(random: Random = Random.Default): List<Port> {
        val coastal = BoardTopology.coastalEdgesOrdered
        val portTypes = standardPortTypes.shuffled(random)
        return BoardTopology.defaultHarborCoastalIndices.mapIndexed { id, coastalIdx ->
            val edgeId = coastal[coastalIdx]
            val edge = BoardTopology.edges.getValue(edgeId)
            Port(
                id = id,
                edgeId = edgeId,
                vertexIds = listOf(edge.v1, edge.v2),
                type = portTypes[id]
            )
        }
    }

    fun generateDevCardDeck(random: Random = Random.Default): List<DevCardType> = buildList {
        repeat(14) { add(DevCardType.VITEZ) }
        repeat(5) { add(DevCardType.TOCKA_ZMAGE) }
        repeat(2) { add(DevCardType.GRADNJA_CEST) }
        repeat(2) { add(DevCardType.LETO_OBILJA) }
        repeat(2) { add(DevCardType.MONOPOL) }
    }.shuffled(random)
}
