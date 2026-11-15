package me.cortex.voxy.seedgen.terrain;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.cortex.voxy.seedgen.VoxySeedGen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

public final class TreeTemplate {
   private final String name;
   private final TreeTemplate.Column[][] columnsByRotation;
   private final Int2ObjectMap<TreeTemplate.Column> columns;
   private final int side;
   private final int maxRadius;
   private final int height;
   private static final double WATERLINE_FRACTION = 0.3333333333333333D;

   private TreeTemplate(String name, TreeTemplate.Column[][] columnsByRotation, int maxRadius, int height) {
      this.name = name;
      this.columnsByRotation = columnsByRotation;
      this.columns = null;
      this.side = 2 * maxRadius + 1;
      this.maxRadius = maxRadius;
      this.height = height;
   }

   private TreeTemplate(String name, Int2ObjectMap<TreeTemplate.Column> columns, int maxRadius, int height) {
      this.name = name;
      this.columnsByRotation = null;
      this.columns = columns;
      this.side = 2 * maxRadius + 1;
      this.maxRadius = maxRadius;
      this.height = height;
   }

   public String name() {
      return this.name;
   }

   public int maxRadius() {
      return this.maxRadius;
   }

   public int height() {
      return this.height;
   }

   public TreeTemplate.Column columnAt(int rotation, int offsetX, int offsetZ) {
      if (this.columnsByRotation != null) {
         int x = offsetX + this.maxRadius;
         int z = offsetZ + this.maxRadius;
         return x >= 0 && z >= 0 && x < this.side && z < this.side ? this.columnsByRotation[rotation & 3][x * this.side + z] : null;
      } else if (offsetX >= -32768 && offsetX <= 32767 && offsetZ >= -32768 && offsetZ <= 32767) {
         int back = -rotation & 3;
         return (TreeTemplate.Column)this.columns.get(pack(rotateX(offsetX, offsetZ, back), rotateZ(offsetX, offsetZ, back)));
      } else {
         return null;
      }
   }

   private static int pack(int x, int z) {
      return (x & '\uffff') << 16 | z & '\uffff';
   }

   public static TreeTemplate load(String name, InputStream in) throws Exception {
      return load(name, in, TreeTemplate.Anchor.TRUNK);
   }

   static TreeTemplate grown(String name, List<BlockPos> positions, List<BlockState> states) {
      Map<BlockState, Integer> index = new HashMap();
      List<BlockState> palette = new ArrayList();
      int count = positions.size();
      int[] xs = new int[count];
      int[] ys = new int[count];
      int[] zs = new int[count];
      int[] ids = new int[count];

      for(int i = 0; i < count; ++i) {
         BlockState state = ((BlockState)states.get(i)).getBlock().defaultBlockState();
         Integer id = (Integer)index.get(state);
         if (id == null) {
            id = palette.size();
            index.put(state, id);
            palette.add(state);
         }

         BlockPos pos = (BlockPos)positions.get(i);
         xs[i] = pos.getX();
         ys[i] = pos.getY();
         zs[i] = pos.getZ();
         ids[i] = id;
      }

      BlockState[] paletteArray = (BlockState[])palette.toArray(new BlockState[0]);
      int[] pinned = findAnchor(paletteArray, xs, ys, zs, ids, count);
      return bake(name, paletteArray, xs, ys, zs, ids, count, pinned[0], pinned[1], pinned[2], true);
   }

   static TreeTemplate placed(String name, List<BlockPos> positions, List<BlockState> states) {
      Map<BlockState, Integer> index = new HashMap();
      List<BlockState> palette = new ArrayList();
      int count = positions.size();
      int[] xs = new int[count];
      int[] ys = new int[count];
      int[] zs = new int[count];
      int[] ids = new int[count];

      for(int i = 0; i < count; ++i) {
         BlockState state = ((BlockState)states.get(i)).getBlock().defaultBlockState();
         Integer id = (Integer)index.get(state);
         if (id == null) {
            id = palette.size();
            index.put(state, id);
            palette.add(state);
         }

         BlockPos pos = (BlockPos)positions.get(i);
         xs[i] = pos.getX();
         ys[i] = pos.getY();
         zs[i] = pos.getZ();
         ids[i] = id;
      }

      return bake(name, (BlockState[])palette.toArray(new BlockState[0]), xs, ys, zs, ids, count, 0, 0, 0, false);
   }

   private static boolean isWeather(BlockState state) {
      String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
      return id.equals("snow") || id.equals("powder_snow");
   }

   public static TreeTemplate load(String name, InputStream in, TreeTemplate.Anchor anchor) throws Exception {
      CompoundTag root = NbtIo.readCompressed(in);
      BlockState[] palette = readPalette(root.getList("palette", 10));
      ListTag blocks = root.getList("blocks", 10);
      int count = blocks.size();
      int[] xs = new int[count];
      int[] ys = new int[count];
      int[] zs = new int[count];
      int[] states = new int[count];
      int solid = 0;

      for(int i = 0; i < count; ++i) {
         CompoundTag entry = blocks.getCompound(i);
         ListTag pos = entry.getList("pos", 3);
         int state = entry.getInt("state");
         if (state < palette.length && !palette[state].isAir() && (anchor != TreeTemplate.Anchor.TRUNK || !isWeather(palette[state]))) {
            xs[solid] = pos.getInt(0);
            ys[solid] = pos.getInt(1);
            zs[solid] = pos.getInt(2);
            states[solid] = state;
            ++solid;
         }
      }

      int[] var10000;
      switch (anchor.ordinal()) {
         case 0:
            var10000 = findAnchor(palette, xs, ys, zs, states, solid);
            break;
         case 1:
            var10000 = findFootprint(xs, ys, zs, solid);
            break;
         case 2:
            var10000 = findWaterline(xs, ys, zs, solid);
            break;
         default:
            throw new IncompatibleClassChangeError();
      }

      int[] pinned = var10000;
      return bake(name, palette, xs, ys, zs, states, solid, pinned[0], pinned[1], pinned[2], true);
   }

   private static BlockState[] readPalette(ListTag palette) {
      BlockState[] states = new BlockState[palette.size()];

      for(int i = 0; i < states.length; ++i) {
         states[i] = TreeTemplate.BlockStates.parse(palette.getCompound(i));
      }

      return states;
   }

   private static int[] findAnchor(BlockState[] palette, int[] xs, int[] ys, int[] zs, int[] states, int count) {
      int lowestLog = Integer.MAX_VALUE;
      long sumX = 0L;
      long sumZ = 0L;
      int logs = 0;

      for(int i = 0; i < count; ++i) {
         if (TreeTemplate.BlockStates.isTrunk(palette[states[i]])) {
            if (ys[i] < lowestLog) {
               lowestLog = ys[i];
               sumX = (long)xs[i];
               sumZ = (long)zs[i];
               logs = 1;
            } else if (ys[i] == lowestLog) {
               sumX += (long)xs[i];
               sumZ += (long)zs[i];
               ++logs;
            }
         }
      }

      if (logs > 0) {
         return new int[]{Math.round((float)sumX / (float)logs), Math.round((float)sumZ / (float)logs), lowestLog};
      } else {
         int lowest = Integer.MAX_VALUE;

         for(int i = 0; i < count; ++i) {
            lowest = Math.min(lowest, ys[i]);
         }

         long midX = 0L;
         long midZ = 0L;
         int onFloor = 0;

         for(int i = 0; i < count; ++i) {
            if (ys[i] == lowest) {
               midX += (long)xs[i];
               midZ += (long)zs[i];
               ++onFloor;
            }
         }

         onFloor = Math.max(1, onFloor);
         return new int[]{(int)(midX / (long)onFloor), (int)(midZ / (long)onFloor), lowest};
      }
   }

   private static int[] findFootprint(int[] xs, int[] ys, int[] zs, int count) {
      int minX = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxZ = Integer.MIN_VALUE;
      int minY = Integer.MAX_VALUE;

      for(int i = 0; i < count; ++i) {
         minX = Math.min(minX, xs[i]);
         maxX = Math.max(maxX, xs[i]);
         minZ = Math.min(minZ, zs[i]);
         maxZ = Math.max(maxZ, zs[i]);
         minY = Math.min(minY, ys[i]);
      }

      return new int[]{(minX + maxX) / 2, (minZ + maxZ) / 2, minY};
   }

   private static int[] findWaterline(int[] xs, int[] ys, int[] zs, int count) {
      int minX = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxZ = Integer.MIN_VALUE;
      int minY = Integer.MAX_VALUE;
      int maxY = Integer.MIN_VALUE;

      for(int i = 0; i < count; ++i) {
         minX = Math.min(minX, xs[i]);
         maxX = Math.max(maxX, xs[i]);
         minZ = Math.min(minZ, zs[i]);
         maxZ = Math.max(maxZ, zs[i]);
         minY = Math.min(minY, ys[i]);
         maxY = Math.max(maxY, ys[i]);
      }

      int waterline = minY + (int)Math.round((double)(maxY - minY) * 0.3333333333333333D);
      return new int[]{(minX + maxX) / 2, (minZ + maxZ) / 2, waterline};
   }

   private static TreeTemplate bake(String name, BlockState[] palette, int[] xs, int[] ys, int[] zs, int[] states, int count, int anchorX, int anchorZ, int baseY, boolean turnable) {
      Int2ObjectMap<List<int[]>> stacks = new Int2ObjectOpenHashMap();
      int maxRadius = 0;
      int height = 0;

      for(int i = 0; i < count; ++i) {
         int dx = xs[i] - anchorX;
         int dz = zs[i] - anchorZ;
         int dy = ys[i] - baseY;
         if (dy >= 0) {
            ((List)stacks.computeIfAbsent(pack(dx, dz), (k) -> new ArrayList())).add(new int[]{dy, states[i]});
            maxRadius = Math.max(maxRadius, Math.max(Math.abs(dx), Math.abs(dz)));
            height = Math.max(height, dy + 1);
         }
      }

      Int2ObjectMap<TreeTemplate.Column> columns = new Int2ObjectOpenHashMap(stacks.size());
      stacks.forEach((key, stack) -> columns.put(key, toColumn(stack, palette)));
      if (!turnable) {
         return new TreeTemplate(name, columns, maxRadius, height);
      } else {
         int side = 2 * maxRadius + 1;
         final int finalRadius = maxRadius;
         TreeTemplate.Column[][] squares = new TreeTemplate.Column[4][side * side];
         columns.forEach((key, column) -> {
            int dx = (short)(key >>> 16);
            int dz = (short)key.intValue();

            for(int rotation = 0; rotation < 4; ++rotation) {
               int x = rotateX(dx, dz, rotation) + finalRadius;
               int z = rotateZ(dx, dz, rotation) + finalRadius;
               squares[rotation][x * side + z] = turned(column, rotation);
            }

         });
         return new TreeTemplate(name, squares, maxRadius, height);
      }
   }

   private static TreeTemplate.Column toColumn(List<int[]> stack, BlockState[] palette) {
      stack.sort((a, b) -> Integer.compare(a[0], b[0]));
      List<TreeTemplate.Span> spans = new ArrayList();
      int runBottom = ((int[])stack.get(0))[0];
      int runState = ((int[])stack.get(0))[1];
      int previous = runBottom;

      for(int i = 1; i < stack.size(); ++i) {
         int y = ((int[])stack.get(i))[0];
         int state = ((int[])stack.get(i))[1];
         boolean contiguous = y == previous + 1;
         if (!contiguous || state != runState) {
            spans.add(new TreeTemplate.Span(runBottom, previous + 1, palette[runState]));
            runBottom = y;
            runState = state;
         }

         previous = y;
      }

      spans.add(new TreeTemplate.Span(runBottom, previous + 1, palette[runState]));
      return new TreeTemplate.Column((TreeTemplate.Span[])spans.toArray(new TreeTemplate.Span[0]), previous + 1);
   }

   private static TreeTemplate.Column turned(TreeTemplate.Column column, int rotation) {
      Rotation turn = Rotation.values()[rotation & 3];
      if (turn == Rotation.NONE) {
         return column;
      } else {
         TreeTemplate.Span[] spans = column.spans();
         TreeTemplate.Span[] after = null;

         for(int i = 0; i < spans.length; ++i) {
            BlockState rotated = spans[i].state().rotate(turn);
            if (rotated != spans[i].state()) {
               if (after == null) {
                  after = (TreeTemplate.Span[])spans.clone();
               }

               after[i] = new TreeTemplate.Span(spans[i].bottom(), spans[i].top(), rotated);
            }
         }

         return after == null ? column : new TreeTemplate.Column(after, column.top());
      }
   }

   private static int rotateX(int dx, int dz, int rotation) {
      int var10000;
      switch (rotation & 3) {
         case 1:
            var10000 = -dz;
            break;
         case 2:
            var10000 = -dx;
            break;
         case 3:
            var10000 = dz;
            break;
         default:
            var10000 = dx;
      }

      return var10000;
   }

   private static int rotateZ(int dx, int dz, int rotation) {
      int var10000;
      switch (rotation & 3) {
         case 1:
            var10000 = dx;
            break;
         case 2:
            var10000 = -dz;
            break;
         case 3:
            var10000 = -dx;
            break;
         default:
            var10000 = dz;
      }

      return var10000;
   }

   public static enum Anchor {
      TRUNK,
      FOOTPRINT,
      WATERLINE;
   }

   static final class BlockStates {
      private BlockStates() {
      }

      static BlockState parse(CompoundTag entry) {
         String name = entry.contains("Name", 8) ? entry.getString("Name") : "minecraft:air";

         try {
            ResourceLocation id = new ResourceLocation(name);
            Block block = (Block)BuiltInRegistries.BLOCK.get(id);
            if (block == null) {
               return Blocks.AIR.defaultBlockState();
            } else {
               BlockState state = block.defaultBlockState();
               CompoundTag properties = entry.getCompound("Properties");

               for(String key : properties.getAllKeys()) {
                  Property<?> property = block.getStateDefinition().getProperty(key);
                  if (property != null) {
                     state = with(state, property, properties.getString(key));
                  }
               }

               return state;
            }
         } catch (RuntimeException var9) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen could not read block {} from a tree template", name);
            return Blocks.AIR.defaultBlockState();
         }
      }

      private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String written) {
         return (BlockState)property.getValue(written).map((value) -> (BlockState)state.setValue(property, value)).orElse(state);
      }

      static boolean isTrunk(BlockState state) {
         String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
         return id.endsWith("_log") || id.endsWith("_stem") || id.endsWith("_wood") || id.endsWith("_hyphae") || id.equals("mangrove_roots") || id.equals("muddy_mangrove_roots");
      }
   }

   public static record Column(TreeTemplate.Span[] spans, int top) {
      static final TreeTemplate.Column EMPTY = new TreeTemplate.Column(new TreeTemplate.Span[0], 0);
   }

   public static record Span(int bottom, int top, BlockState state) {
   }
}
